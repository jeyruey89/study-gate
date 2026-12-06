package local.studygate;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Every setting and counter of Study Gate, in one SharedPreferences file. */
final class Prefs {
    static final String[] SUBJECTS = {"math", "chinese", "english", "malay", "science", "general", "geography"};
    static final String[] DEFAULT_GUARDED = {"com.google.android.youtube.tv", "org.smarttube.stable"};
    static final int[] INTERVALS = {5, 10, 15, 20, 30, 45, 60};

    // Wrong-answer rules
    static final int RULE_ADD_AND_WAIT = 0;   // +1 question and wait 30 s for a new one
    static final int RULE_ADD_ONLY = 1;       // +1 question, new one at once
    static final int RULE_SHOW_ANSWER = 2;    // show the right answer, then a new question

    private Prefs() {}

    static SharedPreferences p(Context c) {
        return c.getSharedPreferences("studygate", Context.MODE_PRIVATE);
    }

    // ---- settings ------------------------------------------------------------------------------------

    static int age(Context c) { return p(c).getInt("age", 6); }
    static boolean uiEnglish(Context c) { return "en".equals(p(c).getString("ui", "zh")); }
    /** "zh", "en" or "both": how bilingual subjects (math, science, general, geography) are shown. */
    static String questionLang(Context c) { return p(c).getString("qlang", "both"); }
    static int intervalMinutes(Context c) { return p(c).getInt("interval", 15); }
    static int questionsPerBreak(Context c) { return p(c).getInt("perBreak", 2); }
    static int wrongRule(Context c) { return p(c).getInt("wrongRule", RULE_ADD_AND_WAIT); }
    static int wrongWaitSeconds(Context c) { return p(c).getInt("wrongWait", 30); }
    static boolean speak(Context c) { return p(c).getBoolean("speak", true); }
    static boolean enabled(Context c) { return p(c).getBoolean("enabled", true); }

    static boolean subjectOn(Context c, String s) { return p(c).getBoolean("subj_" + s, true); }

    static Set<String> guarded(Context c) {
        return new HashSet<>(p(c).getStringSet("guarded", new HashSet<>(Arrays.asList(DEFAULT_GUARDED))));
    }

    // ---- quiz state (survives restarts) --------------------------------------------------------------

    static long watchMillis(Context c) { return p(c).getLong("watchMs", 0); }
    static boolean quizDue(Context c) { return p(c).getBoolean("quizDue", false); }
    static int remaining(Context c) { return p(c).getInt("remaining", 0); }

    // ---- time limits: daily watch limit and bedtime lock -----------------------------------------------

    static final int[] DAILY_LIMITS = {0, 30, 45, 60, 90, 120, 180};          // minutes, 0 = no limit
    static final int[] BED_STARTS = {1200, 1230, 1260, 1290, 1320};            // minutes after midnight
    static final int[] BED_ENDS = {360, 390, 420, 450, 480};

    static int dailyLimitMinutes(Context c) { return p(c).getInt("dailyLimit", 0); }
    static boolean bedtimeOn(Context c) { return p(c).getBoolean("bedtimeOn", false); }
    static int bedStart(Context c) { return p(c).getInt("bedStart", 1260); }
    static int bedEnd(Context c) { return p(c).getInt("bedEnd", 420); }

    static String clock(int minutes) {
        return String.format(java.util.Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }

    /** Why guarded apps are locked right now ("bed", "limit"), or null. Bedtime may run past midnight. */
    static String lockReason(Context c) {
        if (bedtimeOn(c)) {
            java.time.LocalTime t = java.time.LocalTime.now();
            int now = t.getHour() * 60 + t.getMinute(), s = bedStart(c), e = bedEnd(c);
            boolean in = s <= e ? now >= s && now < e : now >= s || now < e;
            if (in) return "bed";
        }
        int limit = dailyLimitMinutes(c);
        if (limit > 0 && p(c).getLong("todayWatchMs", 0) >= limit * 60_000L) return "limit";
        return null;
    }

    // ---- parent pause ---------------------------------------------------------------------------------

    /** Paused until this wall-clock time (0 = not paused). */
    static long pausedUntil(Context c) { return p(c).getLong("pausedUntil", 0); }
    /** Paused until the TV restarts: the boot id the pause was set in. */
    static String pausedBoot(Context c) { return p(c).getString("pausedBoot", ""); }

    static boolean paused(Context c, String bootId) {
        return System.currentTimeMillis() < pausedUntil(c) || (!bootId.isEmpty() && bootId.equals(pausedBoot(c)));
    }

    // ---- parent PIN: only a salted hash is kept --------------------------------------------------------

    static boolean hasPin(Context c) { return !p(c).getString("pinHash", "").isEmpty(); }

    static void setPin(Context c, String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String s = hex(salt);
        p(c).edit().putString("pinSalt", s).putString("pinHash", hash(s, pin)).apply();
        syncTile(c);
    }

    /** The setup tile on the TV Home screen exists only while there is no parent PIN. */
    static void syncTile(Context c) {
        try {
            c.getPackageManager().setComponentEnabledSetting(new android.content.ComponentName(c, "local.studygate.SetupTile"),
                    hasPin(c) ? android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                            : android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP);
        } catch (RuntimeException e) {
            android.util.Log.w("StudyGate", "setup tile", e);
        }
    }

    static boolean checkPin(Context c, String pin) {
        String salt = p(c).getString("pinSalt", ""), want = p(c).getString("pinHash", "");
        return !want.isEmpty() && MessageDigest.isEqual(want.getBytes(StandardCharsets.US_ASCII),
                hash(salt, pin).getBytes(StandardCharsets.US_ASCII));
    }

    /** Milliseconds left of the wrong-PIN lockout (0 = not locked). Saved, so closing the screen does not reset it. */
    static long pinLockRemaining(Context c) {
        return Math.max(0, p(c).getLong("pinLockUntil", 0) - System.currentTimeMillis());
    }

    /**
     * Checks a PIN typed on the TV and counts failures: every 5 wrong tries in a row lock all PIN entry for
     * 5, 10, 20, 40 then 60 minutes. A right PIN resets the count. While locked, nothing is accepted.
     */
    static boolean attemptPin(Context c, String pin) {
        if (pinLockRemaining(c) > 0) return false;
        SharedPreferences sp = p(c);
        if (checkPin(c, pin)) {
            sp.edit().putInt("pinFails", 0).apply();
            return true;
        }
        int fails = sp.getInt("pinFails", 0) + 1;
        SharedPreferences.Editor e = sp.edit().putInt("pinFails", fails);
        if (fails % 5 == 0) {
            long minutes = Math.min(60, 5L << Math.min(4, fails / 5 - 1));
            e.putLong("pinLockUntil", System.currentTimeMillis() + minutes * 60_000L);
        }
        e.apply();
        return false;
    }

    static String lockText(Context c) {
        long min = (pinLockRemaining(c) + 59_999) / 60_000;
        return T.s(c, "密码错误太多次，请 " + min + " 分钟后再试。", "Too many wrong PINs. Try again in " + min + " min.");
    }

    static void clearPin(Context c) {
        p(c).edit().remove("pinSalt").remove("pinHash").remove("pinFails").remove("pinLockUntil").apply();
        syncTile(c);
    }

    private static String hash(String salt, String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest((salt + ":" + pin).getBytes(StandardCharsets.UTF_8));
            for (int i = 0; i < 20000; i++) h = md.digest(h);   // slows down guessing
            return hex(h);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    // ---- daily statistics ------------------------------------------------------------------------------

    /** Resets the "today" counters when the date changed. */
    static void rollDay(Context c) {
        String today = LocalDate.now().toString();
        String oldDay = p(c).getString("day", "");
        if (!today.equals(oldDay)) {
            if (!oldDay.isEmpty()) Report.archive(c, oldDay);   // keep yesterday's totals for the weekly report
            p(c).edit().putString("day", today).putLong("todayWatchMs", 0).putInt("todayAnswered", 0)
                    .putInt("todayCorrect", 0).putInt("todayBreaks", 0).putInt("helpsToday", 0)
                    .putInt("togetherToday", 0).apply();
        }
    }

    static void countAnswer(Context c, String subject, boolean correct) {
        rollDay(c);
        SharedPreferences sp = p(c);
        SharedPreferences.Editor e = sp.edit()
                .putInt("todayAnswered", sp.getInt("todayAnswered", 0) + 1)
                .putInt("totalAnswered", sp.getInt("totalAnswered", 0) + 1)
                .putInt("ans_" + subject, sp.getInt("ans_" + subject, 0) + 1);
        if (correct) {
            e.putInt("todayCorrect", sp.getInt("todayCorrect", 0) + 1)
                    .putInt("totalCorrect", sp.getInt("totalCorrect", 0) + 1)
                    .putInt("ok_" + subject, sp.getInt("ok_" + subject, 0) + 1)
                    .putInt("stars", sp.getInt("stars", 0) + 1);
        }
        e.apply();
        Report.subjectAnswer(c, subject, correct);
    }

    static int stars(Context c) { return p(c).getInt("stars", 0); }

    // ---- adaptive difficulty ---------------------------------------------------------------------------

    static final int ADAPT_WINDOW = 8, ADAPT_MIN = 6;

    static boolean adaptive(Context c) { return p(c).getBoolean("adaptive", true); }

    /** Difficulty step for a subject: -1 easier (one age down), 0 normal, +1 harder (one age up). */
    static int level(Context c, String subject) {
        return adaptive(c) ? p(c).getInt("lvl_" + subject, 0) : 0;
    }

    /**
     * Keeps the last {@link #ADAPT_WINDOW} results of a subject. With at least {@link #ADAPT_MIN} of them:
     * 85% right or more moves the subject up a step, 40% or less moves it down; the window then starts over.
     */
    static void adapt(Context c, String subject, boolean correct) {
        if (!adaptive(c)) return;
        SharedPreferences sp = p(c);
        String w = sp.getString("res_" + subject, "") + (correct ? "1" : "0");
        if (w.length() > ADAPT_WINDOW) w = w.substring(w.length() - ADAPT_WINDOW);
        int lvl = sp.getInt("lvl_" + subject, 0);
        if (w.length() >= ADAPT_MIN) {
            int ok = 0;
            for (int i = 0; i < w.length(); i++) if (w.charAt(i) == '1') ok++;
            double acc = ok / (double) w.length();
            if (acc >= 0.85 && lvl < 1) { lvl++; w = ""; }
            else if (acc <= 0.4 && lvl > -1) { lvl--; w = ""; }
        }
        sp.edit().putString("res_" + subject, w).putInt("lvl_" + subject, lvl).apply();
    }
}
