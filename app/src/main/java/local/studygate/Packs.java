package local.studygate;

import android.content.Context;
import android.util.Log;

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
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Question packs: extra question files the parent brings in by hand, from a web address (https), a USB stick (file
 * picker) or the packs folder (files/packs/, filled over ADB). Each pack is one JSON list of questions in the normal
 * format.
 *
 * Safety is the same as for the GitHub update: every question must pass QuestionBank.fromJson and
 * QuestionSync.safe, only the questions that pass are saved, a pack with none is refused, a pack can add or
 * override questions but never remove any, and a picture can only be one that is already in the app or the update
 * (packs carry no pictures of their own). Nothing happens on its own: a pack is read only when the parent asks.
 */
final class Packs {
    private static final String TAG = "StudyGate";
    static final String DIR = "packs";
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int MAX_QUESTIONS = 2000;
    private static final int MAX_PACKS = 20;
    private static final Pattern FILE = Pattern.compile("[A-Za-z0-9_-]{1,60}\\.json");

    private Packs() {}

    static File dir(Context c) {
        return new File(c.getFilesDir(), DIR);
    }

    /** Pack files saved on the TV, by name. */
    static List<File> list(Context c) {
        File[] fs = dir(c).listFiles();
        List<File> out = new ArrayList<>();
        if (fs != null) {
            Arrays.sort(fs);
            for (File f : fs) if (f.isFile() && FILE.matcher(f.getName()).matches()) out.add(f);
        }
        return out;
    }

    /** Adds the saved packs to the bank: same id = overrides, new id = added. */
    static void load(Context c, List<QuestionBank.Question> list) {
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < list.size(); i++) index.put(list.get(i).id, i);
        for (File f : list(c)) {
            try (InputStream in = new FileInputStream(f)) {
                List<QuestionBank.Question> add = new ArrayList<>();
                QuestionBank.parse(QuestionBank.read(in), "pack", add);
                for (QuestionBank.Question q : add) {
                    Integer at = index.get(q.id);
                    if (at != null) {
                        list.set(at, q);
                    } else {
                        index.put(q.id, list.size());
                        list.add(q);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "pack " + f.getName(), e);
            }
        }
    }

    /** Imports a pack from text. {@code name} becomes the saved file name. Returns a one-line result. */
    static String importText(Context c, String name, String text) {
        try {
            String base = name == null ? "" : name.replaceAll("[^A-Za-z0-9_-]", "-").replaceAll("-+", "-");
            if (base.endsWith("-json")) base = base.substring(0, base.length() - 5);
            if (base.length() > 50) base = base.substring(0, 50);
            if (base.isEmpty()) base = "pack";
            String file = base + ".json";
            File d = dir(c);
            if (!d.isDirectory() && !d.mkdirs()) return "Error: could not create the packs folder";
            if (!new File(d, file).isFile() && list(c).size() >= MAX_PACKS) {
                return "Error: too many packs (" + MAX_PACKS + "); remove one first";
            }

            JSONArray arr = new JSONArray(text);
            JSONArray keep = new JSONArray();
            int total = Math.min(arr.length(), MAX_QUESTIONS);
            for (int i = 0; i < total; i++) {
                JSONObject jo = arr.getJSONObject(i);
                QuestionBank.Question q = QuestionBank.fromJson(jo, "pack");
                if (q != null && QuestionSync.safe(q) && (q.image == null || Images.exists(c, q.image))) keep.put(jo);
            }
            if (keep.length() == 0) return "Error: no valid question found in this file";
            write(new File(d, file), keep.toString());
            QuestionBank.reload();
            int bad = total - keep.length();
            return "Imported " + keep.length() + " questions as " + file
                    + (bad > 0 ? " (" + bad + " did not pass the checks)" : "");
        } catch (Exception e) {
            return "Error: not a valid question list";
        }
    }

    /** Reads a pack the file picker gave us (USB stick, download folder...). */
    static String importStream(Context c, String name, InputStream in) {
        try {
            return importText(c, name, QuestionBank.read(new Limited(in, MAX_BYTES)));
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    /** Downloads a pack from an https address (no logins, no token; redirects only to https). */
    static String importUrl(Context c, String url) {
        try {
            url = url.trim();
            for (int hop = 0; hop < 4; hop++) {
                if (!url.startsWith("https://")) return "Error: only https:// addresses are allowed";
                URL u = new URL(url);
                if (u.getUserInfo() != null) return "Error: no logins in the address";
                HttpURLConnection con = (HttpURLConnection) u.openConnection();
                con.setInstanceFollowRedirects(false);
                con.setConnectTimeout(20_000);
                con.setReadTimeout(60_000);
                con.setRequestProperty("User-Agent", "study-gate-app");
                try {
                    int code = con.getResponseCode();
                    if (code == 301 || code == 302 || code == 307 || code == 308) {
                        String next = con.getHeaderField("Location");
                        if (next == null) return "Error: bad redirect";
                        url = new URL(u, next).toString();
                        continue;
                    }
                    if (code != 200) return "Error: the server answered " + code;
                    String path = u.getPath();
                    String name = path.substring(path.lastIndexOf('/') + 1);
                    try (InputStream in = con.getInputStream()) {
                        return importStream(c, name.isEmpty() ? "pack" : name, in);
                    }
                } finally {
                    con.disconnect();
                }
            }
            return "Error: too many redirects";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    /** Folder for packs copied by USB stick / ADB: /sdcard/Android/data/local.studygate/files/packs/ */
    static File inbox(Context c) {
        return c.getExternalFilesDir(DIR);
    }

    /** Imports every .json file in the inbox folder. */
    static String importInbox(Context c) {
        File d = inbox(c);
        File[] fs = d == null ? null : d.listFiles();
        if (fs == null || fs.length == 0) return "Error: no files in the packs folder (" + (d == null ? "unavailable" : d.getPath()) + ")";
        Arrays.sort(fs);
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (File f : fs) {
            if (!f.isFile() || !f.getName().endsWith(".json") || n >= MAX_PACKS) continue;
            n++;
            try (InputStream in = new FileInputStream(f)) {
                sb.append(sb.length() == 0 ? "" : "; ").append(f.getName()).append(": ").append(importStream(c, f.getName(), in));
            } catch (Exception e) {
                sb.append(f.getName()).append(": Error");
            }
        }
        return n == 0 ? "Error: no .json files in the packs folder" : sb.toString();
    }

    /** Removes a saved pack. */
    static String remove(Context c, String name) {
        if (!FILE.matcher(name).matches()) return "Error: bad name";
        boolean ok = new File(dir(c), name).delete();
        QuestionBank.reload();
        return ok ? "Removed " + name : "Error: could not remove " + name;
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

    private static final class Limited extends InputStream {
        private final InputStream in;
        private long left;

        Limited(InputStream in, long max) {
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
                if (left < 0) throw new java.io.IOException("file is too large (limit 2 MB)");
            }
            return n;
        }
    }
}
