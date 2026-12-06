package local.studygate;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;

/**
 * The full-screen "break time" quiz drawn over YouTube/SmartTube. Questions are answered with the remote's
 * D-pad. Holding Back for 3 seconds opens the parent PIN pad (nothing on screen says so). A child can call a
 * parent with "Ask Mum/Dad": the TV calls out loud, and once the parent enters the PIN, two wrong answers go
 * away and the parent gets the explanation to talk it through together.
 */
final class QuizOverlay {
    interface Host {
        void onSolved();
        /** Parent pause: until a wall-clock time, or (untilBoot) until the TV restarts. */
        void onPause(long untilMillis, boolean untilBoot);
    }

    private static final int MAX_REMAINING = 5;
    private static final String[] LABELS = {"A", "B", "C", "D"};

    private final Context c;
    private final Host host;
    private final TextToSpeech tts;
    private final WindowManager windows;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float dp;

    private FrameLayout root;
    private LinearLayout panel;
    private TextView status, subject, question, feedback;
    private final Button[] options = new Button[4];
    private Button speakButton, helpButton;
    private PinPad pinPad;
    private boolean showing, longBackFired, locked;
    private TextView lockView;
    private long lastBackDown;

    private QuestionBank.Shown current;
    private android.widget.ImageView picture;
    private boolean together;          // parent is helping with this question
    private boolean helpCalled;        // child asked for help on this question
    private long waitUntil;            // wrong answer: new question after this time

    QuizOverlay(Context c, TextToSpeech tts, Host host) {
        this.c = c;
        this.tts = tts;
        this.host = host;
        windows = c.getSystemService(WindowManager.class);
        dp = c.getResources().getDisplayMetrics().density;
    }

    boolean isShowing() {
        return showing;
    }

    boolean isLocked() {
        return showing && locked;
    }

    /** Time-limit lock: covers the screen with a message instead of a quiz. Hold Back 3 s still opens the parent menu. */
    void showLock(String message) {
        if (!showing) {
            if (root == null) build();
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
            lp.setTitle("StudyGateLock");
            windows.addView(root, lp);
            showing = true;
        }
        handler.removeCallbacksAndMessages(null);
        if (tts != null) tts.stop();
        locked = true;
        lockView.setText(message);
        lockView.setVisibility(View.VISIBLE);
        if (pinPad == null) panel.setVisibility(View.INVISIBLE);
    }

    private void showPanel() {
        panel.setVisibility(locked ? View.INVISIBLE : View.VISIBLE);
    }

    void show() {
        if (showing) return;
        if (root == null) build();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        lp.setTitle("StudyGateQuiz");
        windows.addView(root, lp);
        showing = true;
        if (current == null) nextQuestion();
        else render(false);
    }

    void hide() {
        if (!showing) return;
        handler.removeCallbacksAndMessages(null);
        if (tts != null) tts.stop();
        try {
            windows.removeView(root);
        } catch (IllegalArgumentException ignored) {
            // already gone
        }
        showing = false;
        locked = false;
        if (lockView != null) lockView.setVisibility(View.GONE);
        closePin();
    }

    /** Forget the question in progress (after a solve or a parent pause). */
    void reset() {
        current = null;
        together = false;
        helpCalled = false;
        waitUntil = 0;
        Prefs.p(c).edit().putBoolean("helpUsedBreak", false).apply();
    }

    // ---- building the screen ---------------------------------------------------------------------------

    private void build() {
        root = new FrameLayout(c) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent e) {
                return onKey(e) || super.dispatchKeyEvent(e);
            }
        };
        root.setBackgroundColor(0xF00B1220);   // the video behind is paused and almost hidden

        panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Math.round(18 * dp);
        panel.setPadding(pad, pad, pad, pad);

        TextView title = text(22, Color.WHITE);
        title.setText(T.s(c, "休息一下，答对才能继续 ☕", "Break time! Answer to keep watching ☕"));
        panel.addView(title);

        status = text(16, 0xFFE8C36A);
        status.setPadding(0, dpx(6), 0, dpx(4));
        panel.addView(status);

        subject = text(15, 0xFF9FB3C8);
        panel.addView(subject);

        question = text(24, Color.WHITE);
        question.setPadding(dpx(12), dpx(10), dpx(12), dpx(10));
        question.setLineSpacing(0, 1.15f);
        panel.addView(question, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        picture = new android.widget.ImageView(c);          // picture questions
        picture.setAdjustViewBounds(true);
        picture.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        picture.setVisibility(View.GONE);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dpx(260), dpx(130));
        ilp.setMargins(0, dpx(2), 0, dpx(6));
        panel.addView(picture, ilp);

        GridLayout grid = new GridLayout(c);
        grid.setColumnCount(2);
        for (int i = 0; i < 4; i++) {
            Button b = new Button(c);
            b.setAllCaps(false);
            b.setTextSize(20);
            b.setMinHeight(dpx(52));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = dpx(400);
            lp.setMargins(dpx(6), dpx(5), dpx(6), dpx(5));
            b.setLayoutParams(lp);
            final int index = i;
            b.setOnClickListener(v -> answer(index));
            Ui.style(b);
            options[i] = b;
            grid.addView(b);
        }
        panel.addView(grid);

        feedback = text(17, 0xFFB9F6CA);
        feedback.setPadding(dpx(12), dpx(6), dpx(12), dpx(2));
        feedback.setLineSpacing(0, 1.1f);
        panel.addView(feedback, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout bottom = new LinearLayout(c);
        bottom.setGravity(Gravity.CENTER);
        bottom.setPadding(0, dpx(4), 0, dpx(14));
        bottom.setClipChildren(false);
        bottom.setClipToPadding(false);
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        speakButton = new Button(c);
        speakButton.setAllCaps(false);
        speakButton.setText(T.s(c, "🔊 再听一次", "🔊 Read again"));
        speakButton.setOnClickListener(v -> speakQuestion());
        helpButton = new Button(c);
        helpButton.setAllCaps(false);
        helpButton.setOnClickListener(v -> onHelp());
        Ui.style(speakButton);
        Ui.style(helpButton);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpx(56));
        LinearLayout.LayoutParams unusedBlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(dpx(12), dpx(8), dpx(12), 0);
        bottom.addView(speakButton, blp);
        bottom.addView(helpButton, blp);
        panel.addView(bottom);

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dpx(900), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC1B2636);
        bg.setCornerRadius(24 * dp);
        panel.setBackground(bg);
        root.addView(panel, plp);

        lockView = text(30, Color.WHITE);
        lockView.setLineSpacing(0, 1.25f);
        lockView.setPadding(dpx(40), dpx(40), dpx(40), dpx(40));
        lockView.setVisibility(View.GONE);
        root.addView(lockView, new FrameLayout.LayoutParams(dpx(900), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));
    }

    // ---- questions ---------------------------------------------------------------------------------------

    private void nextQuestion() {
        together = false;
        helpCalled = false;
        waitUntil = 0;
        current = QuestionBank.next(c);
        if (current == null) {                // no question available (all subjects off?): do not lock the child out
            feedback.setText(T.s(c, "题库是空的，请家长检查设置。", "No questions available. Please check the settings."));
            handler.postDelayed(host::onSolved, 3000);
            return;
        }
        render(true);
    }

    private void render(boolean speakIt) {
        int remaining = Math.max(1, Prefs.remaining(c));
        status.setText(T.s(c, "还需答对 " + remaining + " 题", "Still " + remaining + " to answer")
                + "   ⭐ " + Prefs.stars(c) + "   🤝 " + Prefs.p(c).getInt("familyStars", 0));
        subject.setText(T.subject(c, current.question.subject) + " · "
                + T.s(c, Prefs.age(c) + " 岁", "age " + Prefs.age(c))
                + ("ai".equals(current.question.source) ? " · AI" : "")
                + (current.question.festival != null ? " · 🎉 " + Festival.name(current.question.festival, Prefs.uiEnglish(c)) : ""));
        question.setText(current.text);
        android.graphics.Bitmap bmp = current.question.image == null ? null : Images.load(c, current.question.image);
        if (bmp != null) {
            picture.setImageBitmap(bmp);
            picture.setVisibility(View.VISIBLE);
        } else {
            picture.setImageDrawable(null);
            picture.setVisibility(View.GONE);
        }
        for (int i = 0; i < 4; i++) {
            options[i].setText(LABELS[i] + ".  " + current.options[i]);
            options[i].setVisibility(View.VISIBLE);
            options[i].setEnabled(true);
        }
        feedback.setTextColor(0xFFB9F6CA);
        feedback.setText(together ? togetherText() : "");
        updateHelpButton();
        if (waitUntil > System.currentTimeMillis()) {
            setOptionsEnabled(false);
            countdown();
        } else {
            options[0].requestFocus();
        }
        if (speakIt) speakQuestion();
    }

    private void answer(int i) {
        if (current == null || waitUntil > System.currentTimeMillis()) return;
        boolean correct = i == current.correct;
        QuestionBank.Question q = current.question;
        Prefs.countAnswer(c, q.subject, correct);
        QuestionBank.record(c, q, correct);
        SharedPreferences sp = Prefs.p(c);
        int remaining = Math.max(1, Prefs.remaining(c));
        if (correct) {
            remaining--;
            String extra = "";
            if (together) {
                sp.edit().putInt("familyStars", sp.getInt("familyStars", 0) + 1)
                        .putInt("togetherToday", sp.getInt("togetherToday", 0) + 1).apply();
                extra = T.s(c, "\n🤝 一起答对！合作星 +1", "\n🤝 Solved together! Team star +1");
            }
            sp.edit().putInt("remaining", Math.max(0, remaining)).apply();
            status.setText(T.s(c, "还需答对 " + Math.max(0, remaining) + " 题", "Still " + Math.max(0, remaining) + " to answer")
                    + "   ⭐ " + Prefs.stars(c) + "   🤝 " + sp.getInt("familyStars", 0));
            feedback.setTextColor(0xFFB9F6CA);
            setOptionsEnabled(false);
            if (remaining <= 0) {
                feedback.setText(T.s(c, "✅ 答对了！🎉 太棒了，继续看吧！", "✅ Correct! 🎉 Well done, enjoy your show!") + extra);
                say(T.s(c, "答对了！太棒了！", "Correct! Well done!"), Prefs.uiEnglish(c) ? "en" : "zh");
                handler.postDelayed(host::onSolved, 2200);
            } else {
                feedback.setText(T.s(c, "✅ 答对了！⭐ +1", "✅ Correct! ⭐ +1") + extra);
                say(T.s(c, "答对了！", "Correct!"), Prefs.uiEnglish(c) ? "en" : "zh");
                handler.postDelayed(this::nextQuestion, 1800);
            }
            return;
        }
        // Wrong answer
        int rule = Prefs.wrongRule(c);
        if (rule != Prefs.RULE_SHOW_ANSWER) remaining = Math.min(MAX_REMAINING, remaining + 1);
        sp.edit().putInt("remaining", remaining).apply();
        String right = T.s(c, "❌ 答错了。正确答案是：", "❌ Not quite. The answer is: ") + current.correctText
                + (current.explain.isEmpty() ? "" : "\n" + current.explain);
        feedback.setTextColor(0xFFFFCC80);
        setOptionsEnabled(false);
        status.setText(T.s(c, "还需答对 " + remaining + " 题", "Still " + remaining + " to answer")
                + "   ⭐ " + Prefs.stars(c));
        if (rule == Prefs.RULE_ADD_AND_WAIT) {
            waitUntil = System.currentTimeMillis() + Prefs.wrongWaitSeconds(c) * 1000L;
            feedback.setText(right);
            countdown();
        } else {
            feedback.setText(right);
            handler.postDelayed(this::nextQuestion, rule == Prefs.RULE_ADD_ONLY ? 3500 : 5000);
        }
    }

    private void countdown() {
        long left = (waitUntil - System.currentTimeMillis() + 999) / 1000;
        if (left <= 0) {
            nextQuestion();
            return;
        }
        String base = feedback.getText().toString().replaceAll("\n⏳.*$", "");
        feedback.setText(base + "\n⏳ " + T.s(c, left + " 秒后换一道新题", "New question in " + left + " s"));
        handler.postDelayed(this::countdown, 1000);
    }

    private void setOptionsEnabled(boolean on) {
        for (Button b : options) b.setEnabled(on);
        helpButton.setEnabled(on && helpButton.isEnabled());
        if (!on) speakButton.requestFocus();
    }

    // ---- ask a parent for help ----------------------------------------------------------------------------

    private void updateHelpButton() {
        Prefs.rollDay(c);
        SharedPreferences sp = Prefs.p(c);
        boolean usedThisBreak = sp.getBoolean("helpUsedBreak", false);
        int max = sp.getInt("maxHelps", 5);
        boolean allowed = !usedThisBreak && sp.getInt("helpsToday", 0) < max && !together;
        helpButton.setVisibility(sp.getBoolean("helpOn", true) ? View.VISIBLE : View.GONE);
        if (helpCalled && !together) {
            helpButton.setText(T.s(c, "👨‍👩‍👧 家长来了", "👨‍👩‍👧 Parent is here"));
            helpButton.setEnabled(true);
        } else {
            helpButton.setText(T.s(c, "🙋 请爸爸妈妈帮忙", "🙋 Ask Mum or Dad"));
            helpButton.setEnabled(allowed);
        }
    }

    private void onHelp() {
        if (current == null) return;
        if (!helpCalled) {
            helpCalled = true;
            feedback.setTextColor(0xFF80D8FF);
            feedback.setText(T.s(c, "🙋 正在请爸爸妈妈来帮忙……\n爸爸妈妈来了，请按「家长来了」。",
                    "🙋 Calling Mum or Dad…\nWhen they arrive, press \"Parent is here\"."));
            try {
                new ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_BEEP2, 600);
            } catch (RuntimeException ignored) {
                // no tone generator: the voice is enough
            }
            handler.postDelayed(() -> say(T.s(c, "爸爸妈妈，请来帮帮我！", "Mum, Dad, please come and help me!"),
                    Prefs.uiEnglish(c) ? "en" : "zh"), 700);
            updateHelpButton();
            helpButton.requestFocus();
            return;
        }
        // The parent arrived: confirm with the PIN (so a child cannot use help as a shortcut).
        if (!Prefs.hasPin(c)) {
            startTogether();
            return;
        }
        openPin(T.s(c, "家长请输入密码，一起想这一题", "Parent PIN: let's solve this one together"), pin -> {
            closePin();
            startTogether();
        });
    }

    private void startTogether() {
        SharedPreferences sp = Prefs.p(c);
        sp.edit().putInt("helpsToday", sp.getInt("helpsToday", 0) + 1).putBoolean("helpUsedBreak", true).apply();
        together = true;
        // Two wrong answers go away.
        int removed = 0;
        for (int i = 0; i < 4 && removed < 2; i++) {
            if (i != current.correct) {
                options[i].setVisibility(View.INVISIBLE);
                options[i].setEnabled(false);
                removed++;
            }
        }
        feedback.setTextColor(0xFF80D8FF);
        feedback.setText(togetherText());
        updateHelpButton();
        for (Button b : options) if (b.getVisibility() == View.VISIBLE) { b.requestFocus(); break; }
    }

    private String togetherText() {
        String tip = current.explain.isEmpty() ? "" : T.s(c, "\n给家长的提示：", "\nTip for the parent: ") + current.explain;
        return T.s(c, "👨‍👩‍👧 和爸爸妈妈一起想一想！去掉了两个错的答案。",
                "👨‍👩‍👧 Think it through together! Two wrong answers are gone.") + tip;
    }

    // ---- parent PIN: pause or open settings ----------------------------------------------------------------

    private boolean onKey(KeyEvent e) {
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                longBackFired = false;
                lastBackDown = System.currentTimeMillis();
                handler.postDelayed(longBack, 3000);
            } else if (e.getAction() == KeyEvent.ACTION_UP) {
                handler.removeCallbacks(longBack);
                if (!longBackFired && pinPad != null) closePin();   // a short Back closes the PIN pad
            }
            return true;                                            // Back never leaves the quiz
        }
        switch (code) {                                             // no playing the video behind the quiz
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD:
                return true;
            default:
                return false;                                       // D-pad, OK and volume work as usual
        }
    }

    private final Runnable longBack = this::onLongBack;

    private void onLongBack() {
        longBackFired = true;
        if (pinPad != null) return;
        if (!Prefs.hasPin(c)) {
            feedback.setTextColor(0xFFFFCC80);
            feedback.setText(T.s(c, "还没有设定家长密码：请在「设置 > 应用 > Study Gate」打开设置。",
                    "No parent PIN yet: open Settings > Apps > Study Gate to set one."));
            return;
        }
        openPin(T.s(c, "家长模式", "Parent mode"), pin -> {
            closePin();
            showParentMenu();
        });
    }

    private interface PinOk {
        void ok(String pin);
    }

    private void openPin(String title, PinOk ok) {
        if (Prefs.pinLockRemaining(c) > 0) {
            feedback.setTextColor(0xFFFFCC80);
            feedback.setText(Prefs.lockText(c));
            return;
        }
        pinPad = new PinPad(c, title, new PinPad.Listener() {
            @Override
            public void onPin(String pin) {
                if (Prefs.attemptPin(c, pin)) {
                    ok.ok(pin);
                } else if (Prefs.pinLockRemaining(c) > 0) {
                    closePin();
                    feedback.setTextColor(0xFFFFCC80);
                    feedback.setText(Prefs.lockText(c));
                } else {
                    pinPad.clear(T.s(c, "密码不对", "Wrong PIN"));
                }
            }

            @Override
            public void onCancel() {
                closePin();
            }
        });
        panel.setVisibility(View.INVISIBLE);
        root.addView(pinPad, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        pinPad.focusFirst();
    }

    private void closePin() {
        if (pinPad != null && root != null) root.removeView(pinPad);
        pinPad = null;
        if (panel != null) {
            showPanel();
            if (current != null && !locked) {
                for (Button b : options) if (b.isEnabled() && b.getVisibility() == View.VISIBLE) { b.requestFocus(); return; }
                speakButton.requestFocus();
            }
        }
    }

    private void showParentMenu() {
        LinearLayout menu = new LinearLayout(c);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dpx(28);
        menu.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF2202833);
        bg.setCornerRadius(16 * dp);
        menu.setBackground(bg);
        TextView t = text(22, Color.WHITE);
        t.setText(T.s(c, "家长模式：暂停答题", "Parent mode: pause the quiz"));
        menu.addView(t);
        long now = System.currentTimeMillis();
        long midnight = LocalDate.now().plusDays(1).atTime(LocalTime.MIDNIGHT)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        addMenu(menu, T.s(c, "暂停 1 小时", "Pause 1 hour"), () -> host.onPause(now + 3_600_000L, false));
        addMenu(menu, T.s(c, "暂停 2 小时", "Pause 2 hours"), () -> host.onPause(now + 7_200_000L, false));
        addMenu(menu, T.s(c, "今天不用答题", "No quiz for the rest of today"), () -> host.onPause(midnight, false));
        addMenu(menu, T.s(c, "直到电视关机", "Until the TV restarts"), () -> host.onPause(0, true));
        addMenu(menu, T.s(c, "⚙ 打开设置", "⚙ Open settings"), () -> {
            String token = UUID.randomUUID().toString();
            Prefs.p(c).edit().putString("unlockToken", token).putLong("unlockAt", System.currentTimeMillis()).apply();
            c.startActivity(new Intent(c, SettingsActivity.class).putExtra("token", token)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        });
        addMenu(menu, T.s(c, "取消", "Cancel"), () -> { });
        panel.setVisibility(View.INVISIBLE);
        root.addView(menu, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        menu.getChildAt(1).requestFocus();
    }

    private void addMenu(LinearLayout menu, String label, Runnable action) {
        Button b = new Button(c);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(20);
        Ui.style(b);
        b.setOnClickListener(v -> {
            root.removeView(menu);
            showPanel();
            action.run();
            if (showing && current != null && !locked) options[0].requestFocus();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dpx(420), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpx(8);
        menu.addView(b, lp);
    }

    // ---- read aloud ------------------------------------------------------------------------------------------

    private void speakQuestion() {
        if (current == null || !Prefs.speak(c)) return;
        String lang = current.ttsLang;
        StringBuilder sb = new StringBuilder(firstLine(current.text));
        String[] labels = {"A", "B", "C", "D"};
        for (int i = 0; i < 4; i++) {
            if (options[i].getVisibility() != View.VISIBLE) continue;
            sb.append(". ").append(labels[i]).append(", ").append(firstPart(current.options[i]));
        }
        say(sb.toString(), lang);
    }

    private void say(String text, String lang) {
        if (tts == null || !Prefs.speak(c)) return;
        Locale loc = QuestionBank.locale(lang);
        int ok = tts.isLanguageAvailable(loc);
        if (ok < TextToSpeech.LANG_AVAILABLE && "ms".equals(lang)) loc = new Locale("id", "ID"); // Malay ≈ Indonesian
        tts.setLanguage(loc);
        boostVolume();
        android.os.Bundle params = new android.os.Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f);   // full speech volume
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "studygate");
    }

    // Louder reading: raise the TV (or soundbar) volume a few steps while the question is read, then put it back.
    private int savedVolume = -1;

    private void boostVolume() {
        int steps = Prefs.p(c).getInt("speakBoost", 3);
        AudioManager am = c.getSystemService(AudioManager.class);
        if (steps <= 0 || am == null) return;
        if (savedVolume < 0) {
            savedVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.min(max, savedVolume + steps), 0);
        }
        tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
            @Override public void onStart(String id) { }
            @Override public void onDone(String id) { handler.postDelayed(QuizOverlay.this::restoreVolume, 300); }
            @Override public void onError(String id) { handler.post(QuizOverlay.this::restoreVolume); }
            @Override public void onStop(String id, boolean interrupted) { if (!interrupted) handler.post(QuizOverlay.this::restoreVolume); }
        });
    }

    private void restoreVolume() {
        if (savedVolume < 0 || tts.isSpeaking()) return;
        AudioManager am = c.getSystemService(AudioManager.class);
        if (am != null) am.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0);
        savedVolume = -1;
    }

    private static String firstLine(String s) {
        int i = s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
    }

    private static String firstPart(String s) {
        int i = s.indexOf("  /  ");
        return i < 0 ? s : s.substring(0, i);
    }

    // ---- helpers ---------------------------------------------------------------------------------------------

    /** The answer in focus is bright yellow with a thick white border and dark text; the others stay dark grey. */
    private void style(Button b) {
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, shape(0xFFFFD54F, 0xFFFFFFFF, 4));
        states.addState(new int[]{-android.R.attr.state_enabled}, shape(0x55394656, 0x00000000, 0));
        states.addState(new int[]{}, shape(0xFF394656, 0xFF56677C, 1));
        b.setBackground(states);
        b.setTextColor(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {-android.R.attr.state_enabled}, {}},
                new int[]{0xFF111111, 0x88FFFFFF, 0xFFFFFFFF}));
        b.setOnFocusChangeListener((v, has) -> v.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f)
                .setDuration(120).start());
    }

    private GradientDrawable shape(int fill, int stroke, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(12 * dp);
        if (strokeDp > 0) g.setStroke(dpx(strokeDp), stroke);
        return g;
    }

    private TextView text(float sp, int color) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private int dpx(float v) {
        return Math.round(v * dp);
    }
}
