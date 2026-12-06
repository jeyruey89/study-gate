package local.studygate;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Syncs the question files from GitHub daily or weekly (the parent's choice), whenever the TV has a network. */
public class SyncJob extends JobService {
    static final int PERIODIC = 20;
    static final int NOW = 21;

    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        js.cancel(PERIODIC);
        if (!Prefs.p(c).getBoolean("syncOn", false) || !QuestionSync.configured(c)) return;
        long day = 24 * 60 * 60 * 1000L;
        long period = "weekly".equals(Prefs.p(c).getString("syncFreq", "daily")) ? 7 * day : day;
        js.schedule(new JobInfo.Builder(PERIODIC, new ComponentName(c, SyncJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(period, period / 4)
                .setPersisted(true)
                .build());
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
        if (params.getJobId() == PERIODIC && !Prefs.p(this).getBoolean("syncOn", false)) return false;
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
        return true;
    }
}
