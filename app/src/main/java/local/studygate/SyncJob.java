package local.studygate;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * Runs one question sync when a parent presses "Update questions now" (or the ADB SET_SYNC command). There is no
 * automatic schedule: nothing contacts the network unless a parent asks.
 */
public class SyncJob extends JobService {
    static final int NOW = 21;
    private static final int OLD_PERIODIC = 20;   // version 1.1.0 development builds scheduled this; remove it

    /** Removes the daily/weekly job that earlier builds may have scheduled. */
    static void cancelPeriodic(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js != null) js.cancel(OLD_PERIODIC);
    }

    static void runNow(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        js.schedule(new JobInfo.Builder(NOW, new ComponentName(c, SyncJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        Context app = getApplicationContext();
        new Thread(() -> {
            String r = QuestionSync.sync(app);
            // A network or rate-limit problem is worth retrying; a wrong repository name is not.
            boolean retry = r.startsWith("Error") && (r.contains("rate-limited") || r.contains("timed out")
                    || r.contains("Unable to resolve"));
            jobFinished(params, retry);
        }, "studygate-sync").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
