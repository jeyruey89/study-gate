package local.studygate;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A PIN keypad for the TV remote. The digits are in a new random order every time it opens, so a child who
 * watches which button a parent presses learns nothing. Entered digits show as dots only.
 */
final class PinPad extends LinearLayout {
    interface Listener {
        void onPin(String pin);
        void onCancel();
    }

    private final StringBuilder entered = new StringBuilder();
    private final TextView dots;
    private final TextView message;
    private Button first;

    PinPad(Context c, String title, Listener listener) {
        super(c);
        float dp = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Math.round(24 * dp);
        setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF2202833);
        bg.setCornerRadius(16 * dp);
        setBackground(bg);

        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(22);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        addView(t);

        dots = new TextView(c);
        dots.setTextSize(30);
        dots.setTextColor(0xFFE8C36A);
        dots.setGravity(Gravity.CENTER);
        dots.setMinHeight(Math.round(48 * dp));
        dots.setText(" ");
        addView(dots);

        message = new TextView(c);
        message.setTextSize(15);
        message.setTextColor(0xFFFF8A80);
        message.setGravity(Gravity.CENTER);
        addView(message);

        GridLayout grid = new GridLayout(c);
        grid.setColumnCount(3);
        List<String> keys = new ArrayList<>(Arrays.asList("0", "1", "2", "3", "4", "5", "6", "7", "8", "9"));
        Collections.shuffle(keys);
        keys.add(9, "⌫");          // bottom row: ⌫, last digit, ✓
        keys.add("✓");
        for (String k : keys) {
            Button b = new Button(c);
            b.setText(k);
            b.setTextSize(24);
            b.setAllCaps(false);
            Ui.style(b);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = Math.round(96 * dp);
            lp.height = Math.round(64 * dp);
            lp.setMargins(Math.round(4 * dp), Math.round(4 * dp), Math.round(4 * dp), Math.round(4 * dp));
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                switch (k) {
                    case "⌫":
                        if (entered.length() > 0) entered.setLength(entered.length() - 1);
                        break;
                    case "✓":
                        if (entered.length() >= 4) listener.onPin(entered.toString());
                        else message.setText(T.s(c, "至少 4 位数字", "At least 4 digits"));
                        return;
                    default:
                        if (entered.length() < 8) entered.append(k);
                }
                message.setText("");
                dots.setText(entered.length() == 0 ? " " : "●".repeat(entered.length()));
            });
            if (first == null) first = b;
            grid.addView(b);
        }
        addView(grid);

        Button cancel = new Button(c);
        cancel.setText(T.s(c, "取消", "Cancel"));
        cancel.setAllCaps(false);
        Ui.style(cancel);
        cancel.setOnClickListener(v -> listener.onCancel());
        addView(cancel);
    }

    void clear(String why) {
        entered.setLength(0);
        dots.setText(" ");
        message.setText(why);
    }

    void focusFirst() {
        if (first != null) first.requestFocus();
    }

    /** True while this view or a child has focus: used to keep Back from closing other screens. */
    boolean holds(View v) {
        while (v != null) {
            if (v == this) return true;
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        return false;
    }
}
