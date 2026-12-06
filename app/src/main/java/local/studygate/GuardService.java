package local.studygate;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.view.KeyEvent;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.Set;

/**
 * Runs all the time. Every two seconds it looks at which app is in front (Usage Access). While one of the
 * guarded apps (YouTube, SmartTube by default) is in front and the screen is on, it counts watching time; when
 * the interval is reached a quiz is due. The quiz state is saved, so pressing Home, switching apps or
 * restarting the TV does not skip it: the quiz comes back as soon as a guarded app is in front again.
 */
public class GuardService extends Service implements QuizOverlay.Host {
    private static final String TAG = "StudyGate";
    private static final long TICK = 2000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private QuizOverlay overlay;
    private TextToSpeech tts;
    private UsageStatsManager usage;
    private PowerManager power;
    private AudioManager audio;
    private String foreground = "";
    private long lastQuery, lastTick, lastSave;
    private String bootId = "";

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            try {
                step();
            } catch (RuntimeException e) {
                Log.w(TAG, "guard step", e);
            }
            handler.postDelayed(this, TICK);
        }
    };

    static void start(Context c) {
        if (!Settings.canDrawOverlays(c)) {
            Log.w(TAG, "overlay permission missing; not starting");
            return;
        }
        c.startForegroundService(new Intent(c, GuardService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("guard", "Study Gate", NotificationManager.IMPORTANCE_MIN));
        Notification n = new Notification.Builder(this, "guard")
                .setContentTitle("Study Gate")
                .setContentText("学习锁运行中 / Study Gate is on")
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setOngoing(true)
                .build();
        startForeground(1, n);
        usage = getSystemService(UsageStatsManager.class);
        power = getSystemService(PowerManager.class);
        audio = getSystemService(AudioManager.class);
        bootId = readBootId();
        tts = new TextToSpeech(this, status -> Log.i(TAG, "tts ready: " + status));
        overlay = new QuizOverlay(this, tts, this);
        lastQuery = System.currentTimeMillis() - 60 * 60 * 1000L;   // find what is in front right now
        lastTick = SystemClock.elapsedRealtime();
        handler.post(tick);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    private void step() {
        Prefs.rollDay(this);
        long nowWall = System.currentTimeMillis();
        long now = SystemClock.elapsedRealtime();
        long dt = Math.min(now - lastTick, 5000);
        lastTick = now;

        updateForeground(nowWall);
        Set<String> guarded = Prefs.guarded(this);
        boolean screenOn = power.isInteractive();
        boolean watching = screenOn && guarded.contains(foreground);
        SharedPreferences sp = Prefs.p(this);

        if (!Prefs.enabled(this) || Prefs.paused(this, bootId)) {
            if (overlay.isShowing()) overlay.hide();
            return;
        }

        // Time limits (bedtime, daily limit) come before the quiz: a locked TV does not count watching time.
        String lock = Prefs.lockReason(this);
        if (lock != null) {
            if (watching) {
                String msg = lockMessage(lock);
                if (!overlay.isLocked()) {
                    pauseMedia();
                    overlay.showLock(msg);
                } else if (audio.isMusicActive()) {
                    pauseMedia();
                }
            } else if (overlay.isShowing()) {
                overlay.hide();
            }
            return;
        }
        if (overlay.isLocked()) overlay.hide();     // the limit ended (new day, bedtime over): back to normal

        boolean due = Prefs.quizDue(this);
        if (watching && !due) {
            long watch = Prefs.watchMillis(this) + dt;
            long today = sp.getLong("todayWatchMs", 0) + dt;
            if (watch >= Prefs.intervalMinutes(this) * 60_000L) {
                sp.edit().putBoolean("quizDue", true).putInt("remaining", Prefs.questionsPerBreak(this))
                        .putLong("watchMs", 0).putLong("todayWatchMs", today)
                        .putInt("todayBreaks", sp.getInt("todayBreaks", 0) + 1)
                        .putBoolean("helpUsedBreak", false).apply();
                due = true;
                lastSave = now;
                Log.i(TAG, "quiz due");
            } else if (now - lastSave >= 10_000) {      // saved every 10 s: a restart loses at most that much
                sp.edit().putLong("watchMs", watch).putLong("todayWatchMs", today).apply();
                lastSave = now;
            } else {
                sp.edit().putLong("watchMs", watch).putLong("todayWatchMs", today).apply();
            }
        }

        if (due && watching) {
            if (!overlay.isShowing()) {
                pauseMedia();
                overlay.show();
            } else if (audio.isMusicActive() && !tts.isSpeaking()) {
                pauseMedia();                           // the app started playing again behind the quiz
            }
        } else if (overlay.isShowing() && !guarded.contains(foreground)) {
            overlay.hide();                             // Home or another app: the quiz waits for next time
        }
    }

    private String lockMessage(String reason) {
        if ("bed".equals(reason)) {
            return T.s(this, "😴 睡觉时间到了\n电视明天 " + Prefs.clock(Prefs.bedEnd(this)) + " 以后再看吧。晚安！",
                    "😴 It's bedtime\nThe TV is back after " + Prefs.clock(Prefs.bedEnd(this)) + ". Good night!");
        }
        return T.s(this, "⏰ 今天看够啦\n今天的观看时间（" + Prefs.dailyLimitMinutes(this) + " 分钟）已经用完，明天再看吧！",
                "⏰ That's enough for today\nToday's watching time (" + Prefs.dailyLimitMinutes(this)
                        + " min) is used up. See you tomorrow!");
    }

    /** The package of the activity in front, from the usage events since the last look. */
    private void updateForeground(long now) {
        UsageEvents events = usage.queryEvents(lastQuery, now);
        UsageEvents.Event e = new UsageEvents.Event();
        while (events.hasNextEvent()) {
            events.getNextEvent(e);
            if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) foreground = e.getPackageName();
        }
        lastQuery = now - 1000;   // overlap a little so no event is missed
    }

    private void pauseMedia() {
        sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE);
    }

    private void playMedia() {
        sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY);
    }

    private void sendMediaKey(int code) {
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    // ---- QuizOverlay.Host --------------------------------------------------------------------------------

    @Override
    public void onSolved() {
        Prefs.p(this).edit().putBoolean("quizDue", false).putInt("remaining", 0).putLong("watchMs", 0).apply();
        overlay.reset();
        overlay.hide();
        playMedia();
    }

    @Override
    public void onPause(long untilMillis, boolean untilBoot) {
        SharedPreferences.Editor e = Prefs.p(this).edit()
                .putBoolean("quizDue", false).putInt("remaining", 0).putLong("watchMs", 0);
        if (untilBoot) e.putString("pausedBoot", bootId);
        else e.putLong("pausedUntil", untilMillis);
        e.apply();
        overlay.reset();
        overlay.hide();
        playMedia();
    }

    static String readBootId() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/sys/kernel/random/boot_id"))) {
            String s = r.readLine();
            if (s != null && !s.trim().isEmpty()) return s.trim();
        } catch (Exception ignored) {
            // fall back to the boot time, to the minute
        }
        return String.valueOf((System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 60_000L);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        if (overlay != null) overlay.hide();
        if (tts != null) tts.shutdown();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
