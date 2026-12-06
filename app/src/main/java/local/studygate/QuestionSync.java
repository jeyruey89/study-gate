package local.studygate;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Optional: pulls question files from a GitHub repository folder (the project's questions/ folder, or a family's
 * own fork) into files/synced/. Only api.github.com over HTTPS is contacted. A private repository needs a
 * fine-grained, read-only token (Contents: read) that the parent enters once; a public one needs nothing.
 *
 * Safety: every question passes the same checks as the built-in bank; a file with no valid question is ignored;
 * synced questions override built-in ones with the same id and add new ones, so a bad or empty sync can never
 * leave the child without questions. A file is downloaded again only when its Git blob SHA changed.
 */
final class QuestionSync {
    private static final String TAG = "StudyGate";
    static final String DIR = "synced";
    static final String DEFAULT_PATH = "questions";
    /** The project's own public repository: a parent only has to press "Update questions now". */
    static final String DEFAULT_REPO = "jeyruey89/study-gate";
    private static final String API = "https://api.github.com/";
    private static final int MAX_QUESTIONS_PER_FILE = 3000;
    private static final int MAX_TEXT = 300;
    private static final int MAX_FILES = 30;
    private static final int MAX_BYTES = 6 * 1024 * 1024;
    private static final Pattern REPO = Pattern.compile("[A-Za-z0-9_.-]{1,100}/[A-Za-z0-9_.-]{1,100}");
    private static final Pattern REF = Pattern.compile("[A-Za-z0-9._/-]{1,100}");
    private static final Pattern PATH = Pattern.compile("[A-Za-z0-9_./-]{1,100}");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");   // ids are stored comma-separated
    private static final Pattern FILE = Pattern.compile("[A-Za-z0-9_-]{1,60}\\.json");
    private static final Object LOCK = new Object();

    private QuestionSync() {}

    static boolean configured(Context c) {
        return REPO.matcher(Prefs.p(c).getString("syncRepo", DEFAULT_REPO)).matches();
    }

    /** Syncs now. Returns a one-line result, starting with "Error" on failure. */
    static String sync(Context c) {
        synchronized (LOCK) {
            String result;
            try {
                result = run(c);
            } catch (Exception e) {
                Log.w(TAG, "question sync", e);
                result = "Error: " + e.getMessage();
            }
            Prefs.p(c).edit().putLong("syncLast", System.currentTimeMillis()).putString("syncLastResult", result).apply();
            Log.i(TAG, "sync: " + result);
            return result;
        }
    }

    private static String run(Context c) throws Exception {
        SharedPreferences sp = Prefs.p(c);
        String repo = sp.getString("syncRepo", DEFAULT_REPO).trim();
        String branch = sp.getString("syncBranch", "main").trim();
        String path = sp.getString("syncPath", DEFAULT_PATH).trim().replaceAll("^/+|/+$", "");
        String token = sp.getString("syncToken", "").trim();
        if (!REPO.matcher(repo).matches()) return "Error: the repository must look like owner/name";
        if (!REF.matcher(branch).matches() || branch.contains("..")) return "Error: bad branch name";
        if (!PATH.matcher(path).matches() || path.contains("..")) return "Error: bad folder name";

        String listing = get(API + "repos/" + repo + "/contents/" + path + "?ref=" + branch,
                token, false);
        JSONArray items = new JSONArray(listing);

        File dir = new File(c.getFilesDir(), DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) return "Error: could not create the sync folder";
        JSONObject shas = new JSONObject(sp.getString("syncShas", "{}"));
        int files = 0, downloaded = 0, questions = 0, rejected = 0;
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < items.length() && files < MAX_FILES; i++) {
            JSONObject it = items.getJSONObject(i);
            String name = it.optString("name");
            if (!"file".equals(it.optString("type")) || !FILE.matcher(name).matches()) continue;
            files++;
            seen.add(name);
            String sha = it.optString("sha");
            File target = new File(dir, name);
            if (target.isFile() && sha.equals(shas.optString(name))) continue;       // unchanged

            String body = get(API + "repos/" + repo + "/contents/" + path + "/" + name
                    + "?ref=" + branch, token, true);
            List<QuestionBank.Question> parsed = new ArrayList<>();
            JSONArray keep = new JSONArray();                 // only the questions that passed every check are saved
            int total;
            try {
                JSONArray arr = new JSONArray(body);
                total = Math.min(arr.length(), MAX_QUESTIONS_PER_FILE);
                for (int k = 0; k < total; k++) {
                    JSONObject jo = arr.getJSONObject(k);
                    QuestionBank.Question q = QuestionBank.fromJson(jo, "synced");
                    if (q != null && safe(q)) {
                        parsed.add(q);
                        keep.put(jo);
                    }
                }
            } catch (Exception e) {
                rejected++;
                continue;                                                            // not a question list
            }
            if (parsed.isEmpty()) { rejected++; continue; }
            write(target, keep.toString());
            shas.put(name, sha);
            downloaded++;
            questions += parsed.size();
            rejected += total - parsed.size();
        }
        // Files removed from the repository are removed here too.
        File[] have = dir.listFiles();
        if (have != null) {
            for (File f : have) {
                if (f.getName().endsWith(".json") && !seen.contains(f.getName()) && files > 0) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                    shas.remove(f.getName());
                }
            }
        }
        int pics = syncImages(c, repo, branch, path, token, shas);
        sp.edit().putString("syncShas", shas.toString()).apply();
        QuestionBank.reload();
        int now = QuestionBank.countSource(c, "synced");
        if (files == 0) return "Error: no question files (*.json) found in " + repo + "/" + path;
        if (downloaded == 0 && pics > 0) return "Updated " + pics + " picture(s), " + now + " synced questions";
        return downloaded == 0 ? "Up to date: " + now + " synced questions"
                : "Updated " + downloaded + " file(s), " + now + " synced questions" + (pics > 0 ? ", " + pics + " picture(s)" : "")
                + (rejected > 0 ? " (" + rejected + " did not pass the checks)" : "");
    }

    /**
     * Pictures for picture questions: the "images" folder next to the question files. Only small PNGs with a plain
     * name are kept, and only when the bytes really are a PNG. No images folder is fine (nothing to do).
     */
    private static int syncImages(Context c, String repo, String branch, String path, String token, JSONObject shas) {
        int got = 0;
        try {
            JSONArray items;
            try {
                items = new JSONArray(get(API + "repos/" + repo + "/contents/" + path + "/images?ref=" + branch, token, false));
            } catch (IllegalStateException notThere) {
                return 0;
            }
            File dir = new File(c.getFilesDir(), Images.DIR);
            if (!dir.isDirectory() && !dir.mkdirs()) return 0;
            int count = 0;
            for (int i = 0; i < items.length() && count < 300; i++) {
                JSONObject it = items.getJSONObject(i);
                String name = it.optString("name");
                if (!"file".equals(it.optString("type")) || !Images.validName(name)) continue;
                count++;
                String sha = it.optString("sha");
                File target = new File(dir, name);
                String key = "img/" + name;
                if (target.isFile() && sha.equals(shas.optString(key))) continue;
                byte[] png = getBytes(API + "repos/" + repo + "/contents/" + path + "/images/" + name + "?ref=" + branch,
                        token, true, Images.MAX_BYTES);
                boolean isPng = png.length > 8 && (png[0] & 0xff) == 0x89 && png[1] == 'P' && png[2] == 'N' && png[3] == 'G';
                if (!isPng) continue;
                File tmp = new File(target.getPath() + ".tmp");
                try (OutputStream out = new FileOutputStream(tmp)) {
                    out.write(png);
                }
                if (!tmp.renameTo(target)) {
                    //noinspection ResultOfMethodCallIgnored
                    target.delete();
                    if (!tmp.renameTo(target)) continue;
                }
                shas.put(key, sha);
                got++;
            }
        } catch (Exception e) {
            Log.w(TAG, "picture sync", e);
        }
        return got;
    }

    /** True when the question is safe to keep: a plain id (ids are stored comma-separated) and no huge texts. */
    static boolean safe(QuestionBank.Question q) {
        if (!ID.matcher(q.id).matches()) return false;
        List<java.util.Map<String, String>> all = new ArrayList<>(q.options);
        all.add(q.q);
        all.add(q.explain);
        for (java.util.Map<String, String> m : all) {
            for (String v : m.values()) if (v.length() > MAX_TEXT) return false;
        }
        return true;
    }

    /**
     * One GET to the GitHub API. {@code raw} asks for the file's bytes instead of the JSON wrapper. The token is
     * only ever sent to api.github.com: other hosts are refused, and redirects are followed by hand and only
     * when they stay on that host.
     */
    private static String get(String url, String token, boolean raw) throws Exception {
        return new String(getBytes(url, token, raw, MAX_BYTES), StandardCharsets.UTF_8);
    }

    private static byte[] getBytes(String url, String token, boolean raw, int max) throws Exception {
        for (int hop = 0; hop < 4; hop++) {
            if (!url.startsWith(API)) throw new IllegalStateException("refused a request outside api.github.com");
            HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
            con.setInstanceFollowRedirects(false);
            con.setConnectTimeout(20_000);
            con.setReadTimeout(60_000);
            con.setRequestProperty("Accept", raw ? "application/vnd.github.raw+json" : "application/vnd.github+json");
            con.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            con.setRequestProperty("User-Agent", "study-gate-app");
            if (!token.isEmpty()) con.setRequestProperty("Authorization", "Bearer " + token);
            try {
                int code = con.getResponseCode();
                if (code == 301 || code == 302 || code == 307 || code == 308) {   // e.g. a renamed repository
                    String next = con.getHeaderField("Location");
                    if (next == null) throw new IllegalStateException("bad redirect from GitHub");
                    url = next;
                    continue;
                }
                if (code == 401) throw new IllegalStateException("the token was not accepted (401)");
                if (code == 403 || code == 429) throw new IllegalStateException("GitHub refused or rate-limited (" + code + "); try later");
                if (code == 404) throw new IllegalStateException("not found (404): check the repository, folder, branch"
                        + (token.isEmpty() ? " (a private repository needs a token)" : " and that the token can read it"));
                if (code >= 400) throw new IllegalStateException("GitHub error " + code);
                try (InputStream in = new ByteLimited(con.getInputStream(), max)) {
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    return bo.toByteArray();
                }
            } finally {
                con.disconnect();
            }
        }
        throw new IllegalStateException("too many redirects");
    }

    private static void write(File target, String text) throws Exception {
        File tmp = new File(target.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(target)) {
            //noinspection ResultOfMethodCallIgnored
            target.delete();
            if (!tmp.renameTo(target)) throw new IllegalStateException("could not save " + target.getName());
        }
    }

    /** Refuses to read more than a limit, so a wrong URL cannot fill the TV's storage. */
    private static final class ByteLimited extends InputStream {
        private final InputStream in;
        private long left;

        ByteLimited(InputStream in, long max) {
            this.in = in;
            this.left = max;
        }

        @Override
        public int read() throws java.io.IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] b, int off, int len) throws java.io.IOException {
            int n = in.read(b, off, (int) Math.min(len, left + 1));
            if (n > 0) {
                left -= n;
                if (left < 0) throw new java.io.IOException("file is too large");
            }
            return n;
        }

        @Override
        public void close() throws java.io.IOException {
            in.close();
        }
    }
}
