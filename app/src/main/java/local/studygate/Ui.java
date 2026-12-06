package local.studygate;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.widget.Button;

/** One high-contrast button style for every button: the one in focus is bright yellow with a white border. */
final class Ui {
    private Ui() {}

    static void style(Button b) {
        float dp = b.getResources().getDisplayMetrics().density;
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, shape(dp, 0xFFFFD54F, 0xFFFFFFFF, 4));
        states.addState(new int[]{-android.R.attr.state_enabled}, shape(dp, 0x55394656, 0, 0));
        states.addState(new int[]{}, shape(dp, 0xFF394656, 0xFF56677C, 1));
        b.setBackground(states);
        b.setTextColor(new ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {-android.R.attr.state_enabled}, {}},
                new int[]{0xFF111111, 0x88FFFFFF, 0xFFFFFFFF}));
        int pad = Math.round(14 * dp);
        b.setPadding(pad, b.getPaddingTop(), pad, b.getPaddingBottom());
        b.setOnFocusChangeListener((v, has) -> v.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f)
                .setDuration(120).start());
    }

    private static GradientDrawable shape(float dp, int fill, int stroke, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(12 * dp);
        if (strokeDp > 0) g.setStroke(Math.round(strokeDp * dp), stroke);
        return g;
    }
}
