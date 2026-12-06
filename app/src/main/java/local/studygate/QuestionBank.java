package local.studygate;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The question bank: the built-in questions (assets/questions/*.json) plus the ones the optional AI feature
 * added (files/ai_questions.json). Picks the next question for the child's age and the enabled subjects,
 * rotates through subjects, never repeats a question until the pool is used up, and asks a question that was
 * answered wrongly again three questions later.
 */
final class QuestionBank {
    static final String AI_FILE = "ai_questions.json";
    private static final String TAG = "StudyGate";
    private static List<Question> cache;
    private static final Random RANDOM = new Random();

    /** One question as stored: texts per language code ("zh", "en", "ms"). */
    static final class Question {
        String id, subject, source;
        int age, answer;
        int difficulty;          // optional: 1 easy, 2 medium, 3 hard; 0 = not set
        String image;            // optional: file name of a picture (see Images)
        String festival;         // optional: festival key; asked only around that festival (see Festival)
        Map<String, String> q = new LinkedHashMap<>(), explain = new LinkedHashMap<>();
        List<Map<String, String>> options = new ArrayList<>();
    }

    /** A question ready to show: the texts in the chosen language and the options in a random order. */
    static final class Shown {
        Question question;
        String text, explain, ttsLang;
        String[] options = new String[4];
        int correct;
        String correctText;
    }

    private QuestionBank() {}

    static synchronized List<Question> all(Context c) {
        if (cache != null) return cache;
        List<Question> list = new ArrayList<>();
        try {
            String[] files = c.getAssets().list("questions");
            if (files != null) {
                for (String f : files) {
                    if (!f.endsWith(".json")) continue;
                    try (InputStream in = c.getAssets().open("questions/" + f)) {
                        parse(read(in), "built-in", list);
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "built-in questions", e);
        }
        // Questions synced from GitHub: same id = replaces the built-in question, new id = added.
        File[] synced = new File(c.getFilesDir(), QuestionSync.DIR).listFiles();
        if (synced != null) {
            java.util.Arrays.sort(synced);
            Map<String, Integer> index = new HashMap<>();
            for (int i = 0; i < list.size(); i++) index.put(list.get(i).id, i);
            for (File f : synced) {
                if (!f.getName().endsWith(".json")) continue;
                try (InputStream in = new FileInputStream(f)) {
                    List<Question> add = new ArrayList<>();
                    parse(read(in), "synced", add);
                    for (Question q : add) {
                        Integer at = index.get(q.id);
                        if (at != null) {
                            list.set(at, q);
                        } else {
                            index.put(q.id, list.size());
                            list.add(q);
                        }
                    }
                } catch (Exception e) {
                    Log.w(TAG, "synced questions " + f.getName(), e);
                }
            }
        }
        File ai = new File(c.getFilesDir(), AI_FILE);
        if (ai.isFile()) {
            try (InputStream in = new FileInputStream(ai)) {
                parse(read(in), "ai", list);
            } catch (Exception e) {
                Log.w(TAG, "AI questions", e);
            }
        }
        // Packs imported by the parent (URL / USB stick / packs folder): same rules, same override-by-id.
        Packs.load(c, list);
        for (int i = list.size() - 1; i >= 0; i--) {
            Question q = list.get(i);
            if (q.image != null && !Images.exists(c, q.image)) list.remove(i);   // never show a broken picture question
        }
        cache = list;
        Log.i(TAG, "question bank: " + list.size());
        return list;
    }

    static synchronized void reload() {
        cache = null;
    }

    static void parse(String json, String source, List<Question> out) throws Exception {
        JSONArray arr = new JSONArray(json);
        for (int i = 0; i < arr.length(); i++) {
            Question q = fromJson(arr.getJSONObject(i), source);
            if (q != null) out.add(q);
        }
    }

    /** Null when the entry is not a usable question (wrong shape, not exactly 4 different options...). */
    static Question fromJson(JSONObject o, String source) {
        try {
            Question q = new Question();
            q.id = o.getString("id");
            q.subject = o.getString("subject");
            q.age = o.getInt("age");
            q.answer = o.getInt("answer");
            q.source = source;
            q.difficulty = o.optInt("difficulty", 0);
            if (q.difficulty < 0 || q.difficulty > 3) q.difficulty = 0;
            String img = o.optString("image", "");
            if (!img.isEmpty()) {
                if (!Images.validName(img)) return null;
                q.image = img;
            }
            String fest = o.optString("festival", "");
            if (!fest.isEmpty()) {
                if (!Festival.known(fest)) return null;
                q.festival = fest;
            }
            q.q = texts(o.getJSONObject("q"));
            if (o.has("explain")) q.explain = texts(o.getJSONObject("explain"));
            JSONArray opts = o.getJSONArray("options");
            Set<String> seen = new LinkedHashSet<>();
            for (int i = 0; i < opts.length(); i++) {
                Map<String, String> m = texts(opts.getJSONObject(i));
                q.options.add(m);
                seen.add(m.toString());
            }
            if (q.q.isEmpty() || q.options.size() != 4 || seen.size() != 4 || q.answer < 0 || q.answer > 3
                    || !Arrays.asList(Prefs.SUBJECTS).contains(q.subject)) {
                return null;
            }
            return q;
        } catch (Exception e) {
            return null;
        }
    }

    private static Map<String, String> texts(JSONObject o) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String lang : new String[]{"zh", "en", "ms"}) {
            String v = o.optString(lang, "").trim();
            if (!v.isEmpty()) m.put(lang, v);
        }
        return m;
    }

    // ---- choosing the next question -----------------------------------------------------------------------

    static Shown next(Context c) {
        List<Question> pool = all(c);
        int age = Prefs.age(c);
        // The bank is written for ages 6 and 7; younger children get 6, older get 7 (and AI questions for their age).
        int[] have = availableAges(pool);
        int main = clampAge(age, have);
        int review = clampAge(age - 1, have);

        SharedPreferences sp = Prefs.p(c);
        LinkedHashSet<String> done = new LinkedHashSet<>(split(sp.getString("doneIds", "")));
        List<String> wrong = new ArrayList<>(split(sp.getString("wrongIds", "")));
        int sinceWrong = sp.getInt("sinceWrong", 0);

        Question pick = null;
        String force = sp.getString("forceId", "");               // ADB test hook (QUIZ_NOW --es id ...)
        if (!force.isEmpty()) {
            sp.edit().remove("forceId").apply();
            for (Question q : pool) if (q.id.equals(force)) { pick = q; break; }
            if (pick != null) return show(c, pick);
        }
        // A question answered wrongly comes back after three others.
        if (!wrong.isEmpty() && sinceWrong >= 3) {
            String id = wrong.get(0);
            for (Question q : pool) if (q.id.equals(id) && Prefs.subjectOn(c, q.subject)) { pick = q; break; }
            wrong.remove(0);
            sinceWrong = 0;
        }
        if (pick == null) {
            String subject = nextSubject(c, sp);
            // In festival season about one question in three is a festival question (when any are left).
            List<String> season = Festival.active(java.time.LocalDate.now());
            if (!season.isEmpty() && RANDOM.nextInt(3) == 0) {
                pick = choose(pool, c, null, main, done, season, 0);
                if (pick == null) pick = choose(pool, c, null, review, done, season, 0);
            }
            if (pick != null) {
                sinceWrong++;
            } else {
                pick = ordinary(c, pool, subject, age, have, main, review, done);
                sinceWrong++;
            }
        }
        if (pick == null) return null;
        sp.edit().putString("wrongIds", String.join(",", wrong)).putInt("sinceWrong", sinceWrong).apply();
        return show(c, pick);
    }

    private static Question ordinary(Context c, List<Question> pool, String subject, int age, int[] have, int main,
                                     int review, Set<String> done) {
        Question pick;
        {
            // Adaptive difficulty: a subject the child finds easy moves up one age level, a hard one moves down.
            int lvl = subject == null ? 0 : Prefs.level(c, subject);
            int target;
            if (lvl != 0) target = clampAge(age + lvl, have);
            else target = RANDOM.nextInt(5) == 0 && review != main ? review : main;
            // Optional difficulty field: a subject going well prefers harder questions, one going badly easier ones.
            pick = choose(pool, c, subject, target, done, null, lvl);
            if (pick == null) pick = choose(pool, c, null, target, done, null, lvl);
            if (pick == null) pick = choose(pool, c, null, main, done, null, 0);
            if (pick == null) {
                // Every question for this age has been answered correctly. They stay retired (the list is only
                // cleared by the parent's reset button): repeat some so the child is never locked out, and let
                // the settings screen tell the parent that the bank needs new questions.
                pick = choose(pool, c, null, main, new LinkedHashSet<String>(), null, 0);
            }
        }
        return pick;
    }

    /** Marks the result: correct answers go to "done"; wrong ones join the queue to be asked again. */
    static void record(Context c, Question q, boolean correct) {
        Prefs.adapt(c, q.subject, correct);
        SharedPreferences sp = Prefs.p(c);
        if (correct) {
            LinkedHashSet<String> done = new LinkedHashSet<>(split(sp.getString("doneIds", "")));
            done.add(q.id);
            List<String> list = new ArrayList<>(done);
            if (list.size() > 8000) list = list.subList(list.size() - 8000, list.size());
            sp.edit().putString("doneIds", String.join(",", list)).apply();
        } else {
            List<String> wrong = new ArrayList<>(split(sp.getString("wrongIds", "")));
            if (!wrong.contains(q.id) && wrong.size() < 50) wrong.add(q.id);
            sp.edit().putString("wrongIds", String.join(",", wrong)).putInt("sinceWrong", 0).apply();
        }
    }

    private static String nextSubject(Context c, SharedPreferences sp) {
        List<String> on = new ArrayList<>();
        for (String s : Prefs.SUBJECTS) if (Prefs.subjectOn(c, s)) on.add(s);
        if (on.isEmpty()) return null;
        int i = sp.getInt("subjectTurn", RANDOM.nextInt(on.size()));
        sp.edit().putInt("subjectTurn", i + 1).apply();
        return on.get(Math.floorMod(i, on.size()));
    }

    /**
     * One random question that fits. {@code season}: null = ordinary questions only (festival questions are left
     * out), else only questions of those festivals. {@code lvl} (adaptive level of the subject) only steers the
     * optional difficulty field: it never excludes a question, it just prefers a matching one.
     */
    private static Question choose(List<Question> pool, Context c, String subject, int age, Set<String> done,
                                   List<String> season, int lvl) {
        List<Question> fit = new ArrayList<>(), preferred = new ArrayList<>();
        for (Question q : pool) {
            if (q.age != age || done.contains(q.id) || !Prefs.subjectOn(c, q.subject)) continue;
            if (subject != null && !subject.equals(q.subject)) continue;
            if (season == null ? q.festival != null : !season.contains(q.festival)) continue;
            fit.add(q);
            if (lvl > 0 ? q.difficulty >= 2 : lvl < 0 ? (q.difficulty == 1 || q.difficulty == 2) : false) preferred.add(q);
        }
        List<Question> from = !preferred.isEmpty() && RANDOM.nextInt(10) < 7 ? preferred : fit;
        return from.isEmpty() ? null : from.get(RANDOM.nextInt(from.size()));
    }

    private static int[] availableAges(List<Question> pool) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (Question q : pool) { lo = Math.min(lo, q.age); hi = Math.max(hi, q.age); }
        return pool.isEmpty() ? new int[]{6, 7} : new int[]{lo, hi};
    }

    private static int clampAge(int age, int[] have) {
        return Math.max(have[0], Math.min(have[1], age));
    }

    // ---- presenting ---------------------------------------------------------------------------------------

    static Shown show(Context c, Question q) {
        Shown s = new Shown();
        s.question = q;
        String lang = Prefs.questionLang(c);
        s.text = pick(q.q, lang, "\n");
        s.explain = q.explain.isEmpty() ? "" : pick(q.explain, lang, "\n");
        s.ttsLang = ttsLang(q.q, lang);
        List<Integer> order = new ArrayList<>(Arrays.asList(0, 1, 2, 3));
        Collections.shuffle(order, RANDOM);
        for (int i = 0; i < 4; i++) {
            int from = order.get(i);
            s.options[i] = pick(q.options.get(from), lang, "  /  ");
            if (from == q.answer) s.correct = i;
        }
        s.correctText = s.options[s.correct];
        return s;
    }

    /** Single-language subjects show their language; bilingual ones follow the setting ("zh", "en" or "both"). */
    static String pick(Map<String, String> t, String lang, String joiner) {
        if (t.containsKey("zh") && t.containsKey("en")) {
            String zh = t.get("zh"), en = t.get("en");
            if ("zh".equals(lang)) return zh;
            if ("en".equals(lang)) return en;
            return same(zh, en) ? en : zh + joiner + en;
        }
        for (String k : new String[]{"zh", "en", "ms"}) if (t.containsKey(k)) return t.get(k);
        return "";
    }

    /** "8 - 3 = ？" and "8 - 3 = ?" are the same text: compare without spaces and with full-width marks folded. */
    private static boolean same(String a, String b) {
        return fold(a).equals(fold(b));
    }

    private static String fold(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (Character.isWhitespace(ch)) continue;
            if (ch >= '！' && ch <= '～') ch = (char) (ch - 0xFEE0);   // full-width ASCII → ASCII
            if (ch == '、') ch = ',';
            sb.append(ch);
        }
        return sb.toString();
    }

    private static String ttsLang(Map<String, String> t, String lang) {
        if (t.containsKey("zh") && t.containsKey("en")) return "en".equals(lang) ? "en" : "zh";
        for (String k : new String[]{"zh", "en", "ms"}) if (t.containsKey(k)) return k;
        return "zh";
    }

    static Locale locale(String lang) {
        switch (lang) {
            case "en": return Locale.UK;
            case "ms": return new Locale("ms", "MY");
            default: return Locale.SIMPLIFIED_CHINESE;
        }
    }

    /** The text for one language only, for read-aloud (falls back to whatever the question has). */
    static String plain(Map<String, String> t, String lang) {
        String v = t.get(lang);
        if (v != null) return v;
        return pick(t, lang, " ");
    }

    // ---- helpers ------------------------------------------------------------------------------------------

    /** Questions for the child's age (enabled subjects) that have not been answered correctly yet. */
    static int unanswered(Context c) {
        List<Question> pool = all(c);
        int main = clampAge(Prefs.age(c), availableAges(pool));
        Set<String> done = new LinkedHashSet<>(split(Prefs.p(c).getString("doneIds", "")));
        int n = 0;
        for (Question q : pool) if (q.age == main && q.festival == null && Prefs.subjectOn(c, q.subject) && !done.contains(q.id)) n++;
        return n;
    }

    /** Questions that were answered correctly and are retired (only those that still exist in the bank). */
    static int answered(Context c) {
        Set<String> done = new LinkedHashSet<>(split(Prefs.p(c).getString("doneIds", "")));
        int n = 0;
        for (Question q : all(c)) if (done.contains(q.id)) n++;
        return n;
    }

    /** Parent's reset: every question can be asked again. Stars and statistics are kept. */
    static void resetAnswered(Context c) {
        Prefs.p(c).edit().remove("doneIds").remove("wrongIds").putInt("sinceWrong", 0).apply();
    }

    static int countSource(Context c, String source) {
        int n = 0;
        for (Question q : all(c)) if (source.equals(q.source)) n++;
        return n;
    }

    static Map<String, Integer> countBySubjectAndAge(Context c) {
        Map<String, Integer> m = new HashMap<>();
        for (Question q : all(c)) m.merge(q.subject + "-" + q.age, 1, Integer::sum);
        return m;
    }

    private static List<String> split(String s) {
        List<String> out = new ArrayList<>();
        for (String x : s.split(",")) if (!x.isEmpty()) out.add(x);
        return out;
    }

    static String read(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }
}
