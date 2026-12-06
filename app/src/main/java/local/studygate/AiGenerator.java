package local.studygate;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Optional: asks an AI model for new questions for the child's age and enabled subjects, checks every one of
 * them like the built-in bank, and adds the good ones to files/ai_questions.json. Two providers: Claude through
 * the official Anthropic Java SDK, or any OpenAI-compatible chat-completions endpoint (DeepSeek, Qwen, OpenAI,
 * a local Ollama...). The API key is entered by the parent on the TV and kept in the app's private storage.
 */
final class AiGenerator {
    private static final String TAG = "StudyGate";
    static final String DEFAULT_CLAUDE_MODEL = "claude-opus-5-5";
    static final String DEFAULT_OPENAI_BASE = "https://api.openai.com/v1";
    private static final int MAX_AI_QUESTIONS = 3000;
    private static final Object LOCK = new Object();

    private AiGenerator() {}

    static boolean configured(Context c) {
        return !Prefs.p(c).getString("aiKey", "").isEmpty();
    }

    /** Generates up to {@code count} questions. Returns a one-line result, starting with "Error" on failure. */
    static String generate(Context c, int count) {
        synchronized (LOCK) {
            String result;
            try {
                result = run(c, count);
            } catch (Exception e) {
                Log.w(TAG, "AI questions", e);
                result = "Error: " + e.getClass().getSimpleName() + ": " + e.getMessage();
            }
            Prefs.p(c).edit().putLong("aiLast", System.currentTimeMillis()).putString("aiLastResult", result).apply();
            Log.i(TAG, "AI: " + result);
            return result;
        }
    }

    private static String run(Context c, int count) throws Exception {
        SharedPreferences sp = Prefs.p(c);
        String key = sp.getString("aiKey", "");
        if (key.isEmpty()) return "Error: no API key";
        int age = Prefs.age(c);
        List<String> subjects = new ArrayList<>();
        for (String s : Prefs.SUBJECTS) if (Prefs.subjectOn(c, s)) subjects.add(s);
        if (subjects.isEmpty()) return "Error: no subject enabled";

        String system = systemPrompt();
        String user = userPrompt(c, age, subjects, count);
        String provider = sp.getString("aiProvider", "claude");
        String reply = "claude".equals(provider)
                ? askClaude(key, sp.getString("aiModel", DEFAULT_CLAUDE_MODEL), system, user)
                : askOpenAiCompatible(key, sp.getString("aiBaseUrl", DEFAULT_OPENAI_BASE),
                        sp.getString("aiModel", "gpt-4o-mini"), system, user);
        return store(c, reply, age, subjects);
    }

    // ---- prompts ------------------------------------------------------------------------------------------

    private static String systemPrompt() {
        return "You write multiple-choice quiz questions for a Malaysian child at a Chinese-medium primary school "
                + "(SJK(C)). An Android TV shows them during a break from YouTube; the child answers with a remote, "
                + "so every question must be short, clear and have exactly one correct answer among 4 options. "
                + "A wrong answer key would teach the child something false, so check every answer before you reply.\n"
                + "Levels: age 5-6 = Malaysian preschool (KSPK); age 7 = Year 1 KSSR; age 8 = Year 2; age 9 = Year 3; "
                + "older = matching KSSR year.\n"
                + "Languages: subject \"chinese\" (华文) uses key \"zh\" only, Simplified Chinese as in Malaysian "
                + "textbooks, pinyin with tone marks; \"english\" uses \"en\" only, British spelling; \"malay\" uses "
                + "\"ms\" only, standard Bahasa Melayu; \"math\", \"science\", \"general\" (常识) and \"geography\" "
                + "give both \"zh\" and \"en\" with the same meaning.\n"
                + "Style: warm and encouraging; Malaysian names and things (Ali, Mei Ling, Siva, roti canai, durian); "
                + "emoji allowed (they show on the TV), no images, links or markdown; nothing scary, violent, "
                + "religious-doctrinal or political; question at most ~60 Chinese or ~120 English characters; each "
                + "option at most ~20 characters; the 4 options all different; \"explain\" is one short friendly "
                + "sentence a parent could read aloud.\n"
                + "Reply with ONLY a JSON array, no other text. Each element: {\"subject\": \"math\", "
                + "\"q\": {\"zh\": \"...\", \"en\": \"...\"}, \"options\": [{...}, {...}, {...}, {...}], "
                + "\"answer\": <0-3, index of the correct option>, \"explain\": {...}, \"tags\": [\"...\"]}.";
    }

    private static String userPrompt(Context c, int age, List<String> subjects, int count) {
        StringBuilder sb = new StringBuilder();
        sb.append("Child's age: ").append(age).append(".\n");
        sb.append("Write ").append(count).append(" new questions, spread evenly over these subjects: ")
                .append(String.join(", ", subjects)).append(".\n");
        sb.append("Vary the topics and difficulty within the level. Do not repeat these existing questions:\n");
        int n = 0;
        for (QuestionBank.Question q : QuestionBank.all(c)) {
            if (q.age != age || !"ai".equals(q.source)) continue;
            String t = QuestionBank.pick(q.q, "zh", " ");
            sb.append("- ").append(t.length() > 50 ? t.substring(0, 50) : t).append('\n');
            if (++n >= 60) break;
        }
        if (n == 0) sb.append("- (none yet)\n");
        return sb.toString();
    }

    // ---- Claude (official Anthropic Java SDK) ----------------------------------------------------------------

    private static String askClaude(String key, String model, String system, String user) throws Exception {
        AnthropicClient client = AnthropicOkHttpClient.builder().apiKey(key).build();
        try {
            MessageCreateParams.Builder b = MessageCreateParams.builder()
                    .model(model)
                    .maxTokens(16000L)
                    .system(system)
                    .addUserMessage(user);
            if (supportsEffort(model)) {
                b.outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).build());
            }
            if (supportsServerFallback(model)) {
                // If a safety classifier declines the request, the server retries it on a suitable model.
                b.addBeta("server-side-fallback-2026-07-01");
                b.putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
            }
            BetaMessage msg = client.beta().messages().create(b.build());
            if (msg.stopReason().isPresent() && msg.stopReason().get().equals(BetaStopReason.REFUSAL)) {
                throw new IllegalStateException("the model declined the request");
            }
            return msg.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(t -> t.text())
                    .collect(Collectors.joining());
        } catch (UnauthorizedException e) {
            throw new IllegalStateException("the API key was not accepted", e);
        } catch (RateLimitException e) {
            throw new IllegalStateException("rate limited; will try again later", e);
        } catch (AnthropicServiceException e) {
            throw new IllegalStateException("Claude API error " + e.statusCode(), e);
        } finally {
            client.close();
        }
    }

    /** Effort is accepted by the current Claude models; very old ones reject it. */
    private static boolean supportsEffort(String model) {
        String m = model.toLowerCase(Locale.ROOT);
        return m.startsWith("claude-") && !m.contains("-3-") && !m.contains("haiku-4") && !m.contains("sonnet-4-5");
    }

    /** The server-side refusal fallback ("default") exists for these models. */
    private static boolean supportsServerFallback(String model) {
        String m = model.toLowerCase(Locale.ROOT);
        return m.startsWith("claude-opus-5") || m.startsWith("claude-fable-5") || m.equals("claude-sonnet-5-5");
    }

    // ---- OpenAI-compatible chat completions -------------------------------------------------------------------

    private static String askOpenAiCompatible(String key, String base, String model, String system, String user)
            throws Exception {
        String url = base.replaceAll("/+$", "") + "/chat/completions";
        JSONObject body = new JSONObject()
                .put("model", model)
                .put("temperature", 0.7)
                .put("messages", new JSONArray()
                        .put(new JSONObject().put("role", "system").put("content", system))
                        .put(new JSONObject().put("role", "user").put("content", user)));
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(20_000);
        con.setReadTimeout(180_000);
        con.setRequestMethod("POST");
        con.setDoOutput(true);
        con.setRequestProperty("Content-Type", "application/json");
        con.setRequestProperty("Authorization", "Bearer " + key);
        try (OutputStream out = con.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = con.getResponseCode();
        InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream();
        String text = in == null ? "" : QuestionBank.read(in);
        con.disconnect();
        if (code == 401 || code == 403) throw new IllegalStateException("the API key was not accepted (" + code + ")");
        if (code >= 400) throw new IllegalStateException("HTTP " + code + ": " + (text.length() > 200 ? text.substring(0, 200) : text));
        return new JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
    }

    // ---- checking and storing -------------------------------------------------------------------------------

    private static String store(Context c, String reply, int age, List<String> subjects) throws Exception {
        int start = reply.indexOf('['), end = reply.lastIndexOf(']');
        if (start < 0 || end <= start) return "Error: the reply had no question list";
        JSONArray arr = new JSONArray(reply.substring(start, end + 1));

        Set<String> known = new HashSet<>();
        for (QuestionBank.Question q : QuestionBank.all(c)) known.add(norm(QuestionBank.pick(q.q, "both", " ")));

        File file = new File(c.getFilesDir(), QuestionBank.AI_FILE);
        JSONArray stored = file.isFile() ? new JSONArray(readFile(file)) : new JSONArray();
        long stamp = System.currentTimeMillis() / 1000;
        int added = 0, rejected = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) { rejected++; continue; }
            o.put("id", "ai-" + stamp + "-" + i);
            o.put("age", age);
            String subject = o.optString("subject");
            QuestionBank.Question q = QuestionBank.fromJson(o, "ai");
            if (q == null || !subjects.contains(subject) || !languagesOk(q) || !known.add(norm(QuestionBank.pick(q.q, "both", " ")))) {
                rejected++;
                continue;
            }
            stored.put(o);
            added++;
        }
        // Keep the newest MAX_AI_QUESTIONS.
        JSONArray kept = new JSONArray();
        for (int i = Math.max(0, stored.length() - MAX_AI_QUESTIONS); i < stored.length(); i++) kept.put(stored.get(i));
        File tmp = new File(c.getFilesDir(), QuestionBank.AI_FILE + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(kept.toString().getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(file)) throw new IllegalStateException("could not save the questions");
        QuestionBank.reload();
        return "Added " + added + " AI questions" + (rejected > 0 ? " (" + rejected + " did not pass the checks)" : "")
                + ", " + kept.length() + " AI questions in total";
    }

    /** The texts must be in the languages the subject is shown in. */
    private static boolean languagesOk(QuestionBank.Question q) {
        String need;
        switch (q.subject) {
            case "chinese": need = "zh"; break;
            case "english": need = "en"; break;
            case "malay": need = "ms"; break;
            default: need = "zh+en";
        }
        List<java.util.Map<String, String>> all = new ArrayList<>(q.options);
        all.add(q.q);
        for (java.util.Map<String, String> m : all) {
            if (need.equals("zh+en") ? !(m.containsKey("zh") && m.containsKey("en")) : !m.containsKey(need)) return false;
            for (String v : m.values()) if (v.length() > 160) return false;
        }
        return true;
    }

    private static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}，。？！：、]+", "");
    }

    private static String readFile(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) {
            return QuestionBank.read(in);
        }
    }
}
