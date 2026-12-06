package local.studygate;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The parent's weekly report. A small history (30 days) is kept on the TV: one entry per day with minutes watched,
 * questions answered and right, quiz breaks, and answered/right per subject. Nothing leaves the TV.
 *
 * Stored in Prefs key "hist": {"2026-12-06": {"w": minutes, "a": answered, "c": correct, "b": breaks,
 * "s": {"math": [answered, correct], ...}}}. Subject numbers are written as the child answers; the day totals are
 * written when the day rolls over (see Prefs.rollDay), and today's come from the live counters.
 */
final class Report {
    private static final int KEEP_DAYS = 30;
    private static final String[] ZH_DAYS = {"一", "二", "三", "四", "五", "六", "日"};
    private static final String[] EN_DAYS = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};

    private Report() {}

    private static JSONObject load(SharedPreferences sp) {
        try {
            return new JSONObject(sp.getString("hist", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static JSONObject entry(JSONObject h, String day) throws Exception {
        JSONObject e = h.optJSONObject(day);
        if (e == null) {
            e = new JSONObject();
            h.put(day, e);
        }
        return e;
    }

    /** One answer: counts it for its subject today. */
    static void subjectAnswer(Context c, String subject, boolean correct) {
        try {
            SharedPreferences sp = Prefs.p(c);
            JSONObject h = load(sp);
            JSONObject e = entry(h, LocalDate.now().toString());
            JSONObject s = e.optJSONObject("s");
            if (s == null) {
                s = new JSONObject();
                e.put("s", s);
            }
            JSONArray pair = s.optJSONArray(subject);
            int a = pair == null ? 0 : pair.optInt(0), ok = pair == null ? 0 : pair.optInt(1);
            s.put(subject, new JSONArray().put(a + 1).put(ok + (correct ? 1 : 0)));
            sp.edit().putString("hist", h.toString()).apply();
        } catch (Exception ignored) {
            // the report is a convenience: never break answering because of it
        }
    }

    /** The day is over: write its totals from the live counters, and drop entries older than 30 days. */
    static void archive(Context c, String day) {
        try {
            SharedPreferences sp = Prefs.p(c);
            JSONObject h = load(sp);
            JSONObject e = entry(h, day);
            e.put("w", sp.getLong("todayWatchMs", 0) / 60_000L);
            e.put("a", sp.getInt("todayAnswered", 0));
            e.put("c", sp.getInt("todayCorrect", 0));
            e.put("b", sp.getInt("todayBreaks", 0));
            String oldest = LocalDate.now().minusDays(KEEP_DAYS).toString();
            for (Iterator<String> it = h.keys(); it.hasNext(); ) {
                if (it.next().compareTo(oldest) < 0) it.remove();
            }
            sp.edit().putString("hist", h.toString()).apply();
        } catch (Exception ignored) {
            // see subjectAnswer
        }
    }

    /** The last 7 days (today last), a total, per-subject accuracy and the subject that needs practice. */
    static String text(Context c) {
        Prefs.rollDay(c);
        SharedPreferences sp = Prefs.p(c);
        JSONObject h = load(sp);
        boolean zh = !Prefs.uiEnglish(c);
        LocalDate today = LocalDate.now();
        StringBuilder sb = new StringBuilder();
        int totW = 0, totA = 0, totC = 0, activeDays = 0;
        Map<String, int[]> subjects = new LinkedHashMap<>();

        for (int i = 6; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            JSONObject e = h.optJSONObject(d.toString());
            int w, a, ok, b;
            if (i == 0) {                                       // today: the live counters
                w = (int) (sp.getLong("todayWatchMs", 0) / 60_000L);
                a = sp.getInt("todayAnswered", 0);
                ok = sp.getInt("todayCorrect", 0);
                b = sp.getInt("todayBreaks", 0);
            } else if (e != null) {
                w = e.optInt("w");
                a = e.optInt("a");
                ok = e.optInt("c");
                b = e.optInt("b");
            } else {
                w = a = ok = b = 0;
            }
            JSONObject s = e == null ? null : e.optJSONObject("s");
            if (s != null) {
                for (Iterator<String> it = s.keys(); it.hasNext(); ) {
                    String k = it.next();
                    JSONArray pair = s.optJSONArray(k);
                    if (pair == null) continue;
                    int[] t = subjects.computeIfAbsent(k, x -> new int[2]);
                    t[0] += pair.optInt(0);
                    t[1] += pair.optInt(1);
                }
            }
            totW += w;
            totA += a;
            totC += ok;
            if (w > 0 || a > 0) activeDays++;

            DayOfWeek dow = d.getDayOfWeek();
            String name = (zh ? "周" + ZH_DAYS[dow.getValue() - 1] : EN_DAYS[dow.getValue() - 1]) + " "
                    + String.format(Locale.ROOT, "%02d-%02d", d.getMonthValue(), d.getDayOfMonth());
            sb.append(name).append(i == 0 ? (zh ? "（今天）" : " (today)") : "").append("   ");
            if (w == 0 && a == 0) {
                sb.append("—");
            } else {
                sb.append(zh ? "看 " + w + " 分钟 · 答 " + a + " 题，对 " + ok + pct(ok, a) + " · 休息 " + b + " 次"
                        : "watched " + w + " min · " + a + " answered, " + ok + " right" + pct(ok, a) + " · " + b + " breaks");
            }
            sb.append('\n');
        }

        sb.append('\n');
        if (activeDays == 0) {
            sb.append(zh ? "这一周还没有记录。" : "Nothing recorded this week yet.");
            return sb.toString();
        }
        sb.append(zh ? "合计：看 " + totW + " 分钟（平均每天 " + totW / 7 + " 分钟）· 答 " + totA + " 题，对 " + totC + pct(totC, totA)
                : "Total: " + totW + " min watched (" + totW / 7 + " a day) · " + totA + " answered, " + totC + " right" + pct(totC, totA));

        String weakest = null;
        double weakestAcc = 2;
        StringBuilder sub = new StringBuilder();
        for (String s : Prefs.SUBJECTS) {
            int[] t = subjects.get(s);
            if (t == null || t[0] == 0) continue;
            double acc = t[1] / (double) t[0];
            sub.append(sub.length() == 0 ? "" : "  ·  ").append(T.subject(c, s)).append(' ').append(Math.round(acc * 100))
                    .append("% (").append(t[0]).append(')');
            if (t[0] >= 5 && acc < weakestAcc) {
                weakestAcc = acc;
                weakest = s;
            }
        }
        if (sub.length() > 0) sb.append('\n').append(zh ? "各科正确率：" : "By subject: ").append(sub);
        if (weakest != null && weakestAcc < 0.75) {
            sb.append('\n').append(zh ? "💡 需要多练：" + T.subject(c, weakest) + "（正确率 " + Math.round(weakestAcc * 100) + "%）"
                    : "💡 Needs practice: " + T.subject(c, weakest) + " (" + Math.round(weakestAcc * 100) + "% right)");
        }
        int limit = Prefs.dailyLimitMinutes(c);
        if (limit > 0) {
            sb.append('\n').append(zh ? "每天上限 " + limit + " 分钟。" : "Daily limit: " + limit + " min.");
        }
        return sb.toString();
    }

    private static String pct(int ok, int a) {
        return a == 0 ? "" : " (" + Math.round(ok * 100.0 / a) + "%)";
    }
}
