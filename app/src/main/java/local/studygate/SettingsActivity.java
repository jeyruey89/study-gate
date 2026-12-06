package local.studygate;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Parent settings. Opens only with the parent PIN (or straight from the quiz's parent menu, which already asked
 * for it). The first time, the parent sets the PIN. Not shown on the Home screen: open it from
 * Settings > Apps > Study Gate, or from the quiz (hold Back for 3 seconds).
 */
public class SettingsActivity extends Activity {
    private FrameLayout frame;
    private LinearLayout list;
    private String firstPin;
    private boolean settingsShown;
    private long resetArmedUntil;       // two presses within 6 s are needed to reset the answered list
    private float dp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dp = getResources().getDisplayMetrics().density;
        frame = new FrameLayout(this);
        frame.setBackgroundColor(0xFF0B1220);
        setContentView(frame);

        SharedPreferences sp = Prefs.p(this);
        String token = getIntent().getStringExtra("token");
        boolean viaQuiz = token != null && token.equals(sp.getString("unlockToken", null))
                && System.currentTimeMillis() - sp.getLong("unlockAt", 0) < 60_000;
        sp.edit().remove("unlockToken").apply();
        if (viaQuiz) showSettings();
        else if (!Prefs.hasPin(this)) askNewPin();
        else askPin();
    }

    // ---- PIN -------------------------------------------------------------------------------------------------

    private void askPin() {
        if (Prefs.pinLockRemaining(this) > 0) {
            toast(Prefs.lockText(this));
            finish();
            return;
        }
        PinPad pad = new PinPad(this, T.s(this, "家长密码", "Parent PIN"), new PinPad.Listener() {
            @Override
            public void onPin(String pin) {
                if (Prefs.attemptPin(SettingsActivity.this, pin)) showSettings();
                else if (Prefs.pinLockRemaining(SettingsActivity.this) > 0) {
                    toast(Prefs.lockText(SettingsActivity.this));
                    finish();
                }
                else ((PinPad) frame.getChildAt(0)).clear(T.s(SettingsActivity.this, "密码不对", "Wrong PIN"));
            }

            @Override
            public void onCancel() {
                finish();
            }
        });
        center(pad);
        pad.focusFirst();
    }

    private void askNewPin() {
        firstPin = null;
        PinPad pad = new PinPad(this, T.s(this, "设定家长密码（4-8 位数字）", "Set a parent PIN (4-8 digits)"),
                new PinPad.Listener() {
                    @Override
                    public void onPin(String pin) {
                        PinPad p = (PinPad) frame.getChildAt(0);
                        if (firstPin == null) {
                            firstPin = pin;
                            p.clear(T.s(SettingsActivity.this, "请再输入一次确认", "Enter it again to confirm"));
                        } else if (firstPin.equals(pin)) {
                            Prefs.setPin(SettingsActivity.this, pin);
                            showSettings();
                        } else {
                            firstPin = null;
                            p.clear(T.s(SettingsActivity.this, "两次不一样，请重新输入", "They did not match. Start again"));
                        }
                    }

                    @Override
                    public void onCancel() {
                        if (Prefs.hasPin(SettingsActivity.this)) showSettings(); else finish();
                    }
                });
        center(pad);
        pad.focusFirst();
    }

    private void center(android.view.View v) {
        settingsShown = false;        // a PIN pad is on screen: do not rebuild the list on resume
        frame.removeAllViews();
        frame.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
    }

    // ---- the settings list --------------------------------------------------------------------------------

    private void showSettings() {
        settingsShown = true;
        frame.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = px(48);
        list.setPadding(pad, px(32), pad, px(48));
        scroll.addView(list);
        frame.addView(scroll);
        rebuild();
        GuardService.start(this);
    }

    private void rebuild() {
        list.removeAllViews();
        SharedPreferences sp = Prefs.p(this);
        Prefs.rollDay(this);
        title("Study Gate · " + T.s(this, "学习锁 家长设置", "parent settings"));

        // First-time setup: shown until both permissions are granted, with buttons that open the system pages.
        if (!Settings.canDrawOverlays(this) || !usageGranted()) {
            header(T.s(this, "🚀 首次设置（两步，完成后这里会消失）", "🚀 First-time setup (two steps; this disappears when done)"));
            info(T.s(this, "学习锁需要两个权限才能工作。点下面的按钮，在系统页面里找到 Study Gate 并打开开关，然后按「返回」回到这里。",
                    "Study Gate needs two permissions to work. Press a button, find Study Gate in the system page, switch it on, then press Back to return here."));
            row((Settings.canDrawOverlays(this) ? "✅ " : "⬜ ") + T.s(this, "1. 允许显示在其他应用上层（盖住视频的题目窗口）",
                    "1. Allow display over other apps (the quiz window over the video)"), null, () -> openSystemPage(
                    new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + getPackageName())),
                    T.s(this, "电视 设置 > 应用 > 特殊应用权限 > 显示在其他应用上层 > Study Gate",
                            "TV Settings > Apps > Special app access > Display over other apps > Study Gate")));
            row((usageGranted() ? "✅ " : "⬜ ") + T.s(this, "2. 允许使用情况访问（知道现在开的是哪个 App）",
                    "2. Allow usage access (to see which app is open)"), null, () -> openSystemPage(
                    new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
                    T.s(this, "电视 设置 > 应用 > 特殊应用权限 > 使用情况访问 > Study Gate",
                            "TV Settings > Apps > Special app access > Usage access > Study Gate")));
        }

        // Status
        List<String> problems = new ArrayList<>();
        if (!Settings.canDrawOverlays(this)) problems.add(T.s(this, "缺少「显示在其他应用上层」权限", "Missing \"display over other apps\""));
        if (!usageGranted()) problems.add(T.s(this, "缺少「使用情况访问」权限", "Missing \"usage access\""));
        String bootId = GuardService.readBootId();
        String pause = "";
        if (Prefs.paused(this, bootId)) {
            long until = Prefs.pausedUntil(this);
            pause = until > System.currentTimeMillis()
                    ? T.s(this, "暂停到 ", "Paused until ") + DateUtils.formatDateTime(this, until, DateUtils.FORMAT_SHOW_TIME)
                    : T.s(this, "暂停到电视关机", "Paused until the TV restarts");
        }
        info((problems.isEmpty() ? "" : "⚠ " + String.join("；", problems) + "\n")
                + (Prefs.enabled(this) ? T.s(this, "✅ 答题锁：开启", "✅ Study Gate: on") : T.s(this, "⏸ 答题锁：关闭", "⏸ Study Gate: off"))
                + (pause.isEmpty() ? "" : "  ·  " + pause)
                + "\n" + T.s(this, "今天：看了 ", "Today: watched ") + sp.getLong("todayWatchMs", 0) / 60000
                + T.s(this, " 分钟 · 答题休息 ", " min · breaks ") + sp.getInt("todayBreaks", 0)
                + T.s(this, " 次 · 答对 ", " · correct ") + sp.getInt("todayCorrect", 0) + "/" + sp.getInt("todayAnswered", 0)
                + T.s(this, " · 求助 ", " · asked for help ") + sp.getInt("helpsToday", 0)
                + T.s(this, " 次（一起答对 ", " (solved together ") + sp.getInt("togetherToday", 0) + "）"
                + "\n⭐ " + Prefs.stars(this) + T.s(this, " 颗星星 · 🤝 ", " stars · 🤝 ")
                + sp.getInt("familyStars", 0) + T.s(this, " 颗合作星", " team stars")
                + T.s(this, " · 距离下次答题 ", " · next quiz in ")
                + Math.max(0, Prefs.intervalMinutes(this) - Prefs.watchMillis(this) / 60000) + T.s(this, " 分钟", " min"));

        toggle(T.s(this, "答题锁", "Study Gate"), "enabled", true);
        row(T.s(this, "▶ 测试：打开 YouTube 时立即出题", "▶ Test: quiz as soon as YouTube is open"), null, () -> {
            sp.edit().putBoolean("quizDue", true).putInt("remaining", Prefs.questionsPerBreak(this))
                    .putLong("pausedUntil", 0).putString("pausedBoot", "").apply();
            toast(T.s(this, "好了：打开 YouTube 试试", "Done: open YouTube to try it"));
        });

        header(T.s(this, "暂停（家长看电视）", "Pause (parents watching)"));
        long now = System.currentTimeMillis();
        long midnight = LocalDate.now().plusDays(1).atTime(LocalTime.MIDNIGHT).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        LinearLayout pr = hrow();
        small(pr, T.s(this, "1 小时", "1 hour"), () -> pause(now + 3_600_000L, null));
        small(pr, T.s(this, "2 小时", "2 hours"), () -> pause(now + 7_200_000L, null));
        small(pr, T.s(this, "今天", "Today"), () -> pause(midnight, null));
        small(pr, T.s(this, "直到关机", "Until restart"), () -> pause(0, bootId));
        small(pr, T.s(this, "恢复答题", "Resume"), () -> {
            sp.edit().putLong("pausedUntil", 0).putString("pausedBoot", "").apply();
            rebuild();
        });

        header(T.s(this, "孩子与语言", "Child and language"));
        ageSelector();
        choice(T.s(this, "界面语言", "Interface language"), "ui", new String[]{"zh", "en"}, "zh",
                new String[]{"中文", "English"});
        choice(T.s(this, "数学 / 科学 / 常识 / 地理 的题目语言", "Language for maths, science, general, geography"),
                "qlang", new String[]{"both", "zh", "en"}, "both",
                new String[]{T.s(this, "中英双语", "Chinese + English"), "中文", "English"});
        toggle(T.s(this, "📈 自适应难度（答得好升一级，答得吃力降一级）", "📈 Adaptive difficulty (up when easy, down when hard)"), "adaptive", true);
        toggle(T.s(this, "🔊 自动朗读题目", "🔊 Read questions aloud"), "speak", true);
        cycle(T.s(this, "🔊 朗读时音量加大", "🔊 Louder while reading"), "speakBoost", new int[]{0, 2, 3, 5, 8}, 3,
                v -> v == 0 ? T.s(this, "不加", "Off") : "+" + v + T.s(this, " 格", " steps"));

        header(T.s(this, "答题规则", "Quiz rules"));
        cycle(T.s(this, "每看多少分钟答题", "Quiz after watching"), "interval", Prefs.INTERVALS, 15,
                v -> v + T.s(this, " 分钟", " min"));
        cycle(T.s(this, "每次要答对几题", "Correct answers needed"), "perBreak", new int[]{1, 2, 3, 4, 5}, 2,
                v -> v + T.s(this, " 题", ""));
        choice(T.s(this, "答错了", "Wrong answer"), "wrongRule", null, null, null);
        cycle(T.s(this, "答错后等待", "Wait after a wrong answer"), "wrongWait", new int[]{10, 20, 30, 60}, 30,
                v -> v + T.s(this, " 秒", " s"));

        header(T.s(this, "⏰ 时间限制", "⏰ Time limits"));
        cycle(T.s(this, "每天最多看", "Daily watching limit"), "dailyLimit", Prefs.DAILY_LIMITS, 0,
                v -> v == 0 ? T.s(this, "不限制", "No limit") : v + T.s(this, " 分钟", " min"));
        toggle(T.s(this, "😴 睡觉时间锁（时段内不能看）", "😴 Bedtime lock (no watching in this window)"), "bedtimeOn", false);
        cycle(T.s(this, "睡觉时间从", "Bedtime starts"), "bedStart", Prefs.BED_STARTS, 1260, Prefs::clock);
        cycle(T.s(this, "睡觉时间到", "Bedtime ends"), "bedEnd", Prefs.BED_ENDS, 420, Prefs::clock);
        info(T.s(this, "到了限制，屏幕会显示提示；家长按住「返回」3 秒输入密码可暂停。",
                "At the limit the screen shows a message; a parent can hold Back 3 s and enter the PIN to pause it."));

        header(T.s(this, "🙋 请爸爸妈妈帮忙", "🙋 Ask Mum or Dad"));
        toggle(T.s(this, "显示求助按钮", "Show the help button"), "helpOn", true);
        cycle(T.s(this, "每天最多求助", "Help requests per day"), "maxHelps", new int[]{1, 2, 3, 5, 8, 10}, 5,
                v -> v + T.s(this, " 次", ""));

        header(T.s(this, "科目", "Subjects"));
        LinearLayout sr = hrow();
        for (String s : Prefs.SUBJECTS) {
            boolean on = Prefs.subjectOn(this, s);
            small(sr, (on ? "✅ " : "⬜ ") + T.subject(this, s), () -> {
                sp.edit().putBoolean("subj_" + s, !Prefs.subjectOn(this, s)).apply();
                rebuild();
            });
        }

        header(T.s(this, "要拦截的 App（打开这些 App 时计时）", "Apps to guard (watching time counts in these)"));
        Set<String> guarded = Prefs.guarded(this);
        PackageManager pm = getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0);
        apps.sort((a, b) -> String.valueOf(a.loadLabel(pm)).compareToIgnoreCase(String.valueOf(b.loadLabel(pm))));
        LinearLayout ar = null;
        int n = 0;
        for (ResolveInfo ri : apps) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            if (n++ % 4 == 0) ar = hrow();
            boolean on = guarded.contains(pkg);
            small(ar, (on ? "✅ " : "⬜ ") + ri.loadLabel(pm), () -> {
                Set<String> g = Prefs.guarded(this);
                if (!g.remove(pkg)) g.add(pkg);
                sp.edit().putStringSet("guarded", g).apply();
                rebuild();
            });
        }

        header(T.s(this, "AI 出题（可选）", "AI questions (optional)"));
        toggle(T.s(this, "自动用 AI 生成新题", "Generate new questions with AI"), "aiOn", false);
        choice(T.s(this, "AI 服务商", "AI provider"), "aiProvider", new String[]{"claude", "openai"}, "claude",
                new String[]{"Claude (Anthropic)", T.s(this, "OpenAI 兼容（DeepSeek / 通义 / OpenAI / Ollama）", "OpenAI-compatible (DeepSeek / Qwen / OpenAI / Ollama)")});
        boolean claude = "claude".equals(sp.getString("aiProvider", "claude"));
        edit(T.s(this, "模型", "Model"), "aiModel", claude ? AiGenerator.DEFAULT_CLAUDE_MODEL : "gpt-4o-mini", false);
        if (!claude) edit("Base URL", "aiBaseUrl", AiGenerator.DEFAULT_OPENAI_BASE, false);
        edit("API Key", "aiKey", "", true);
        choice(T.s(this, "多久生成一次（每次 20 题）", "How often (20 questions each time)"), "aiFreq",
                new String[]{"daily", "weekly"}, "daily", new String[]{T.s(this, "每天", "Daily"), T.s(this, "每周", "Weekly")});
        row(T.s(this, "⚡ 现在生成 20 题", "⚡ Generate 20 questions now"), null, () -> {
            if (!AiGenerator.configured(this)) {
                toast(T.s(this, "请先填 API Key", "Enter an API key first"));
                return;
            }
            AiJob.runNow(this);
            toast(T.s(this, "正在生成，约 1 分钟后回来看结果", "Generating; check back in about a minute"));
        });
        long last = sp.getLong("aiLast", 0);
        info(T.s(this, "上次：", "Last run: ") + (last == 0 ? T.s(this, "从未", "never")
                : DateUtils.getRelativeTimeSpanString(last) + " · " + sp.getString("aiLastResult", "")));

        header(T.s(this, "题库更新（从 GitHub，手动）", "Question update (from GitHub, manual)"));
        info(T.s(this, "只有按下面的按钮才会联网更新；不会自动同步。", "Questions are updated only when you press the button below; nothing syncs by itself."));
        edit(T.s(this, "仓库（拥有者/名称）", "Repository (owner/name)"), "syncRepo", QuestionSync.DEFAULT_REPO, false);
        edit(T.s(this, "文件夹", "Folder"), "syncPath", QuestionSync.DEFAULT_PATH, false);
        edit(T.s(this, "分支", "Branch"), "syncBranch", "main", false);
        edit(T.s(this, "Token（私有仓库才需要，只读）", "Token (private repo only, read-only)"), "syncToken", "", true);
        row(T.s(this, "🔄 更新题库", "🔄 Update questions now"), null, () -> {
            if (!QuestionSync.configured(this)) {
                toast(T.s(this, "请先填仓库，例如 owner/study-gate", "Enter the repository first, e.g. owner/study-gate"));
                return;
            }
            SyncJob.runNow(this);
            toast(T.s(this, "正在更新，几秒后回来看结果", "Updating; check back in a few seconds"));
        });
        long syncLast = sp.getLong("syncLast", 0);
        info(T.s(this, "上次更新：", "Last update: ") + (syncLast == 0 ? T.s(this, "从未", "never")
                : DateUtils.getRelativeTimeSpanString(syncLast) + " · " + sp.getString("syncLastResult", "")));

        packsSection(sp);

        header(T.s(this, "📊 本周报告（最近 7 天）", "📊 Weekly report (last 7 days)"));
        info(Report.text(this));

        header(T.s(this, "题库与成绩", "Question bank and results"));
        int builtIn = 0, ai = 0, synced = 0, packs = 0;
        for (QuestionBank.Question q : QuestionBank.all(this)) {
            if ("ai".equals(q.source)) ai++; else if ("synced".equals(q.source)) synced++;
            else if ("pack".equals(q.source)) packs++; else builtIn++;
        }
        StringBuilder acc = new StringBuilder(T.s(this, "内置 ", "Built-in ") + builtIn + T.s(this, " 题 · 同步 ", " · synced ") + synced
                + T.s(this, " 题 · 题包 ", " · packs ") + packs
                + T.s(this, " 题 · AI ", " · AI ") + ai
                + T.s(this, " 题\n各科正确率：", "\nAccuracy by subject: "));
        for (String s : Prefs.SUBJECTS) {
            int a = sp.getInt("ans_" + s, 0), ok = sp.getInt("ok_" + s, 0);
            acc.append(T.subject(this, s)).append(' ').append(a == 0 ? "—" : (ok * 100 / a) + "%").append("  ");
        }
        info(acc.toString());

        // Answered questions are retired for good; the parent sees how many are left and can reset them.
        int left = QuestionBank.unanswered(this);
        int ageNow = Prefs.age(this);
        info((left == 0 ? "⚠ " : "") + T.s(this, "已答对（不再重复）：", "Answered correctly (retired): ") + QuestionBank.answered(this)
                + T.s(this, " 题 · " + ageNow + " 岁还没答过：", " · not yet answered for age " + ageNow + ": ") + left
                + (left == 0 ? T.s(this, " 题。题已经用完，现在会重复旧题：请按「更新题库」或重置。",
                ". All used up, so old questions repeat now: press Update questions or reset.") : ""));
        boolean armed = System.currentTimeMillis() < resetArmedUntil;
        row(armed ? T.s(this, "⚠ 再按一次确认：清空已答题目记录", "⚠ Press again to confirm: clear the answered list")
                : T.s(this, "♻ 重置已答题目（所有题重新开始）", "♻ Reset answered questions (start over)"), null, () -> {
            if (System.currentTimeMillis() < resetArmedUntil) {
                resetArmedUntil = 0;
                QuestionBank.resetAnswered(this);
                toast(T.s(this, "已重置：所有题都可以再出现", "Reset: every question can come back"));
            } else {
                resetArmedUntil = System.currentTimeMillis() + 6000;
                toast(T.s(this, "6 秒内再按一次确认", "Press again within 6 seconds to confirm"));
            }
            rebuild();
        });

        header(T.s(this, "家长密码", "Parent PIN"));
        row(T.s(this, "修改家长密码", "Change the parent PIN"), null, this::askNewPin);
        info(T.s(this, "家长模式：在答题画面按住「返回」键 3 秒。忘记密码：在电脑上运行 scripts\\install.ps1 -ResetPin，或卸载后重装。",
                "Parent mode: hold Back for 3 seconds on the quiz screen. Forgot the PIN: run scripts\\install.ps1 -ResetPin on a computer, or uninstall and reinstall."));
    }

    // ---- row builders -----------------------------------------------------------------------------------

    private void title(String s) {
        TextView t = tv(30, Color.WHITE);
        t.setText(s);
        list.addView(t);
    }

    private static final int PICK_PACK = 41;

    /** Question packs: from an https address, a USB stick / downloads (file picker) or the packs folder. */
    private void packsSection(SharedPreferences sp) {
        header(T.s(this, "题包（网址或 U 盘，手动）", "Question packs (web address or USB stick, manual)"));
        info(T.s(this, "题包是一个 .json 题目文件。只在你按按钮时才读取；题包只能新增或替换题目，不能删除题目；每道题都会检查。",
                "A pack is one .json file of questions. It is read only when you press a button; a pack can add or replace questions, never remove any; every question is checked."));
        LinearLayout r = hrow();
        TextView l = tv(17, Color.WHITE);
        l.setText(T.s(this, "网址（https）", "Address (https)"));
        l.setMinWidth(px(160));
        r.addView(l);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xFF78909C);
        e.setTextSize(17);
        e.setHint("https://…/pack.json");
        Ui.styleEdit(e);
        r.addView(e, new LinearLayout.LayoutParams(px(560), ViewGroup.LayoutParams.WRAP_CONTENT));
        small(r, T.s(this, "导入", "Import"), () -> {
            String url = e.getText().toString().trim();
            if (url.isEmpty()) return;
            toast(T.s(this, "正在下载…", "Downloading…"));
            runPack(() -> Packs.importUrl(this, url));
        });
        row(T.s(this, "💾 从 U 盘 / 文件选择…", "💾 Choose a file (USB stick / downloads)…"), null, () -> {
            try {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                startActivityForResult(i, PICK_PACK);
            } catch (Exception ex) {
                toast(T.s(this, "这台电视没有文件选择器：请用网址，或用 ADB 把文件放进 packs 文件夹（见 docs/question-sync.md）",
                        "This TV has no file picker: use a web address, or copy the file to the packs folder with ADB (see docs/question-sync.md)"));
            }
        });
        row(T.s(this, "📂 导入 packs 文件夹里的文件", "📂 Import files from the packs folder"), null, () -> {
            toast(T.s(this, "文件夹：", "Folder: ") + Packs.inbox(this));
            runPack(() -> Packs.importInbox(this));
        });
        for (java.io.File f : Packs.list(this)) {
            LinearLayout pr = hrow();
            TextView pl = tv(17, Color.WHITE);
            pl.setText("📦 " + f.getName() + "  (" + f.length() / 1024 + " KB)");
            pr.addView(pl, new LinearLayout.LayoutParams(px(560), ViewGroup.LayoutParams.WRAP_CONTENT));
            small(pr, T.s(this, "移除", "Remove"), () -> {
                toast(Packs.remove(this, f.getName()));
                rebuild();
            });
        }
        String last = sp.getString("packLast", "");
        if (!last.isEmpty()) info(T.s(this, "上次导入：", "Last import: ") + last);
    }

    private void runPack(java.util.concurrent.Callable<String> job) {
        new Thread(() -> {
            String res;
            try {
                res = job.call();
            } catch (Exception ex) {
                res = "Error: " + ex.getMessage();
            }
            final String msg = res;
            Prefs.p(this).edit().putString("packLast", msg).apply();
            runOnUiThread(() -> {
                toast(msg);
                rebuild();
            });
        }).start();
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req != PICK_PACK || result != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri uri = data.getData();
        String name = "pack";
        try (android.database.Cursor cur = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (cur != null && cur.moveToFirst()) name = cur.getString(0);
        } catch (Exception ignored) {
            // the name is only a label
        }
        final String fname = name;
        runPack(() -> {
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                return in == null ? "Error: could not open the file" : Packs.importStream(this, fname, in);
            }
        });
    }

    private void header(String s) {
        TextView t = tv(20, 0xFFE8C36A);
        t.setText(s);
        t.setPadding(0, px(22), 0, px(4));
        list.addView(t);
    }

    private void info(String s) {
        TextView t = tv(16, 0xFFB0BEC5);
        t.setText(s);
        t.setPadding(0, px(6), 0, px(6));
        list.addView(t);
    }

    private Button row(String label, String value, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setText(value == null ? label : label + "：  " + value);
        b.setTextSize(18);
        b.setOnClickListener(v -> action.run());
        Ui.style(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(5);
        lp.bottomMargin = px(3);
        list.addView(b, lp);
        return b;
    }

    private LinearLayout hrow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        list.addView(r);
        return r;
    }

    private void small(LinearLayout r, String label, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(17);
        b.setOnClickListener(v -> action.run());
        Ui.style(b, label.startsWith("✅"));       // switched-on choices (subjects, guarded apps) rest on green
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(px(8));
        lp.topMargin = px(4);
        lp.bottomMargin = px(4);
        r.addView(b, lp);
    }

    private void toggle(String label, String key, boolean def) {
        SharedPreferences sp = Prefs.p(this);
        boolean on = sp.getBoolean(key, def);
        Button b = row(label, on ? T.s(this, "开", "On") : T.s(this, "关", "Off"), () -> {
            sp.edit().putBoolean(key, !sp.getBoolean(key, def)).apply();
            if (key.startsWith("ai")) AiJob.schedule(this);
            rebuild();
        });
        Ui.style(b, on);                          // "On" rests on green, "Off" on dark grey
    }

    private interface Fmt {
        String f(int v);
    }

    private void cycle(String label, String key, int[] values, int def, Fmt fmt) {
        SharedPreferences sp = Prefs.p(this);
        int cur = sp.getInt(key, def);
        row(label, fmt.f(cur), () -> {
            int i = 0;
            for (int k = 0; k < values.length; k++) if (values[k] == cur) i = k;
            sp.edit().putInt(key, values[(i + 1) % values.length]).apply();
            rebuild();
        });
    }

    private void choice(String label, String key, String[] values, String def, String[] names) {
        SharedPreferences sp = Prefs.p(this);
        if ("wrongRule".equals(key)) {   // stored as an int
            String[] rules = {T.s(this, "加一题 + 等待后换新题", "+1 question, wait for a new one"),
                    T.s(this, "只加一题", "+1 question only"), T.s(this, "显示正确答案再换题", "Show the answer, then a new one")};
            int cur = Prefs.wrongRule(this);
            row(label, rules[cur], () -> {
                sp.edit().putInt(key, (cur + 1) % 3).apply();
                rebuild();
            });
            return;
        }
        String cur = sp.getString(key, def);
        int i = 0;
        for (int k = 0; k < values.length; k++) if (values[k].equals(cur)) i = k;
        final int index = i;
        row(label, names[i], () -> {
            String next = values[(index + 1) % values.length];
            SharedPreferences.Editor e = sp.edit().putString(key, next);
            if ("aiProvider".equals(key)) e.remove("aiModel");   // the default model differs per provider
            e.apply();
            if (key.startsWith("ai")) AiJob.schedule(this);
            rebuild();
        });
    }

    private void edit(String label, String key, String def, boolean secret) {
        SharedPreferences sp = Prefs.p(this);
        LinearLayout r = hrow();
        TextView l = tv(17, Color.WHITE);
        l.setText(label);
        l.setMinWidth(px(160));
        r.addView(l);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xFF78909C);
        e.setTextSize(17);
        Ui.styleEdit(e);
        String cur = sp.getString(key, def);
        if (secret) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            e.setHint(cur.isEmpty() ? T.s(this, "未设定", "not set") : T.s(this, "已设定（输入新的可替换）", "set (type a new one to replace it)"));
        } else {
            e.setText(cur);
        }
        r.addView(e, new LinearLayout.LayoutParams(px(560), ViewGroup.LayoutParams.WRAP_CONTENT));
        small(r, T.s(this, "保存", "Save"), () -> {
            String v = e.getText().toString().trim();
            if (secret && v.isEmpty()) return;
            sp.edit().putString(key, v.isEmpty() ? def : v).apply();
            AiJob.schedule(this);
            toast(T.s(this, "已保存", "Saved"));
            rebuild();
        });
        if (secret && !cur.isEmpty()) small(r, T.s(this, "清除", "Clear"), () -> {
            sp.edit().remove(key).apply();
            AiJob.schedule(this);
            rebuild();
        });
    }

    /** The child's age: press one of the numbers, or type any age from 3 to 18 and press Save. */
    private void ageSelector() {
        SharedPreferences sp = Prefs.p(this);
        int cur = Prefs.age(this);
        info(T.s(this, "孩子年龄：现在是 " + cur + " 岁。按一个数字，或在下面输入年龄。内置题库是 6、7 岁；8 岁以上用 7 岁的题，再靠「更新题库」或 AI 出题补上更高程度。",
                "Child's age: now " + cur + ". Press a number, or type an age below. The built-in bank is for ages 6 and 7; "
                        + "older children get age-7 questions plus whatever Update questions or AI questions add for their age."));
        LinearLayout r = hrow();
        for (int a = 4; a <= 12; a++) {
            final int age = a;
            small(r, (a == cur ? "✅ " : "") + a, () -> {
                sp.edit().putInt("age", age).apply();
                rebuild();
            });
        }
        LinearLayout t = hrow();
        TextView l = tv(17, Color.WHITE);
        l.setText(T.s(this, "或输入年龄（3–18）", "Or type an age (3–18)"));
        l.setMinWidth(px(220));
        t.addView(l);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xFF78909C);
        e.setHint(String.valueOf(cur));
        e.setTextSize(17);
        Ui.styleEdit(e);
        t.addView(e, new LinearLayout.LayoutParams(px(140), ViewGroup.LayoutParams.WRAP_CONTENT));
        small(t, T.s(this, "保存", "Save"), () -> {
            int v;
            try {
                v = Integer.parseInt(e.getText().toString().trim());
            } catch (NumberFormatException ex) {
                v = -1;
            }
            if (v < 3 || v > 18) {
                toast(T.s(this, "请输入 3 到 18 之间的数字", "Enter a number from 3 to 18"));
                return;
            }
            sp.edit().putInt("age", v).apply();
            toast(T.s(this, "已保存：" + v + " 岁", "Saved: age " + v));
            rebuild();
        });
    }

    /** Opens a system settings page; some TVs lack it, so then say where to find it by hand. */
    private void openSystemPage(Intent intent, String manualPath) {
        try {
            startActivity(intent);
        } catch (RuntimeException e) {
            toast(manualPath);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (settingsShown) {          // back from a system page: show the new permission state, start the guard
            rebuild();
            GuardService.start(this);
        }
    }

    private void pause(long until, String bootId) {
        SharedPreferences.Editor e = Prefs.p(this).edit().putBoolean("quizDue", false).putInt("remaining", 0).putLong("watchMs", 0);
        if (bootId != null) e.putString("pausedBoot", bootId);
        else e.putLong("pausedUntil", until);
        e.apply();
        toast(T.s(this, "已暂停", "Paused"));
        rebuild();
    }

    private boolean usageGranted() {
        android.app.AppOpsManager ops = getSystemService(android.app.AppOpsManager.class);
        return ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED;
    }

    private void toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    private TextView tv(float sp, int color) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private int px(float v) {
        return Math.round(v * dp);
    }
}
