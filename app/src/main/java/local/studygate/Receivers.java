package local.studygate;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Container for the two small receivers. */
final class Receivers {
    private Receivers() {}

    /** Starts the guard after the TV restarts or the app is updated, and keeps the AI schedule. */
    public static class Boot extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            String a = intent.getAction();
            if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
                Prefs.syncTile(context);   // an update must not show the setup tile to a family that already has a PIN
                GuardService.start(context);
                AiJob.schedule(context);
                SyncJob.cancelPeriodic(context);   // sync is manual only
            }
        }
    }

    /**
     * Commands from the computer over ADB only: the receiver requires the DUMP permission, which the adb shell
     * has and ordinary apps cannot get.
     *   am broadcast -n local.studygate/.Receivers\$Admin -a local.studygate.RESET_PIN       (forgotten PIN)
     *   am broadcast -n local.studygate/.Receivers\$Admin -a local.studygate.QUIZ_NOW        (test the quiz)
     *   am broadcast -n local.studygate/.Receivers\$Admin -a local.studygate.SET_AI_KEY --es key <key>
     *   am broadcast -n local.studygate/.Receivers\$Admin -a local.studygate.IMPORT_PACKS   (packs folder on the TV)
     *   am broadcast -n local.studygate/.Receivers\$Admin -a local.studygate.SET_SYNC --es repo owner/name [--es token <t>]
     */
    public static class Admin extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent intent) {
            String a = String.valueOf(intent.getAction());
            switch (a) {
                case "local.studygate.RESET_PIN":
                    Prefs.clearPin(c);
                    setResultData("pin cleared");
                    break;
                case "local.studygate.QUIZ_NOW":
                    Prefs.p(c).edit().putBoolean("quizDue", true).putInt("remaining", Prefs.questionsPerBreak(c))
                            .putLong("pausedUntil", 0).putString("pausedBoot", "").apply();
                    String only = intent.getStringExtra("id");          // test hook: show this one question next
                    if (only != null && !only.isEmpty()) Prefs.p(c).edit().putString("forceId", only).apply();
                    setResultData("quiz due");
                    break;
                case "local.studygate.SET_AI_KEY":
                    String key = intent.getStringExtra("key");
                    if (key != null && !key.trim().isEmpty()) {
                        Prefs.p(c).edit().putString("aiKey", key.trim()).putBoolean("aiOn", true).apply();
                        AiJob.schedule(c);
                        setResultData("key saved");
                    }
                    break;
                case "local.studygate.SET_SYNC":
                    String repo = intent.getStringExtra("repo"), tok = intent.getStringExtra("token");
                    android.content.SharedPreferences.Editor e = Prefs.p(c).edit();
                    if (repo != null && !repo.trim().isEmpty()) e.putString("syncRepo", repo.trim());
                    if (tok != null && !tok.trim().isEmpty()) e.putString("syncToken", tok.trim());
                    e.apply();
                    SyncJob.runNow(c);
                    setResultData("sync saved");
                    break;
                case "local.studygate.IMPORT_PACKS":
                    setResultData(Packs.importInbox(c));
                    break;
                default:
                    break;
            }
        }
    }
}
