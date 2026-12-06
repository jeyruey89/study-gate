package local.studygate;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Fetches new AI questions daily or weekly (the parent's choice), whenever the TV has a network. */
public class AiJob extends JobService {
    static final int PERIODIC = 10;
    static final int NOW = 11;
    static final int PER_RUN = 20;

    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        js.cancel(PERIODIC);
        if (!Prefs.p(c).getBoolean("aiOn", false) || !AiGenerator.configured(c)) return;
        long day = 24 * 60 * 60 * 1000L;
        long period = "weekly".equals(Prefs.p(c).getString("aiFreq", "daily")) ? 7 * day : day;
        js.schedule(new JobInfo.Builder(PERIODIC, new ComponentName(c, AiJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(period, period / 4)
                .setPersisted(true)
                .build());
    }

    static void runNow(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        js.schedule(new JobInfo.Builder(NOW, new ComponentName(c, AiJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        if (params.getJobId() == PERIODIC && !Prefs.p(this).getBoolean("aiOn", false)) return false;
        Context app = getApplicationContext();
        new Thread(() -> {
            String r = AiGenerator.generate(app, PER_RUN);
            boolean retry = r.startsWith("Error") && r.contains("rate limited");
            jobFinished(params, retry);
        }, "studygate-ai").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
