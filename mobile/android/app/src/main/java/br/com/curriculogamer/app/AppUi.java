package br.com.curriculogamer.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

final class AppUi {
    static final int SURFACE = 0xfff4f5fa;
    static final int PANEL = Color.WHITE;
    static final int NAVY = 0xff10182d;
    static final int INK = 0xff171f34;
    static final int MUTED = 0xff58627b;
    static final int LINE = 0xffdce1ed;
    static final int VIOLET = 0xff5842a9;
    static final int SOFT = 0xffedeafd;

    private final Context context;

    AppUi(Context context) {
        this.context = context;
    }

    int dp(float size) {
        return Math.round(size * context.getResources().getDisplayMetrics().density);
    }

    TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    LinearLayout column() {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    LinearLayout row() {
        LinearLayout view = new LinearLayout(context);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    void pad(View view, int horizontal, int vertical) {
        view.setPadding(dp(horizontal), dp(vertical), dp(horizontal), dp(vertical));
    }

    void add(LinearLayout parent, View view, int marginTop) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(marginTop);
        parent.addView(view, params);
    }

    void fillRow(LinearLayout row, View child, int marginLeft) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.leftMargin = dp(marginLeft);
        row.addView(child, params);
    }

    GradientDrawable rounded(int color, int radius, int stroke) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        if (stroke != 0) background.setStroke(dp(1), stroke);
        return background;
    }

    RippleDrawable touchable(int color, int radius, int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(0x286855a9), rounded(color, radius, stroke), null);
    }

    LinearLayout card() {
        LinearLayout view = column();
        view.setBackground(rounded(PANEL, 16, LINE));
        pad(view, 14, 13);
        return view;
    }

    Button action(String text, boolean primary, Runnable onClick) {
        Button button = new Button(context);
        button.setText(text);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setTextColor(primary ? PANEL : INK);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setBackground(touchable(primary ? VIOLET : SOFT, 11, 0));
        button.setStateListAnimator(null);
        pad(button, 8, 6);
        button.setOnClickListener(ignored -> onClick.run());
        return button;
    }

    EditText input(String hint, String value, boolean singleLine) {
        EditText field = new EditText(context);
        field.setTextColor(INK);
        field.setHintTextColor(MUTED);
        field.setTextSize(15);
        field.setHint(hint);
        field.setText(value);
        field.setSingleLine(singleLine);
        field.setMinHeight(dp(48));
        field.setBackground(rounded(PANEL, 10, LINE));
        pad(field, 12, 10);
        return field;
    }
}
