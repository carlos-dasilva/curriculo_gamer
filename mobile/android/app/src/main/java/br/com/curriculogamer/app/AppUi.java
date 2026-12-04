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
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

final class AppUi {
    static final int SURFACE = 0xfff9fafb;
    static final int PANEL = Color.WHITE;
    static final int NAVY = 0xff111827;
    static final int INK = 0xff111827;
    static final int MUTED = 0xff4b5563;
    static final int LINE = 0xffe5e7eb;
    static final int ACCENT = 0xff1d4ed8;
    static final int SOFT = 0xfff3f4f6;
    private static final int CONTROL_LINE = 0xffd1d5db;

    private final Context context;
    private final Typeface regular;
    private final Typeface strong;

    AppUi(Context context) {
        this.context = context;
        regular = font(400, Typeface.DEFAULT);
        strong = font(700, Typeface.DEFAULT_BOLD);
    }

    private Typeface font(int weight, Typeface fallback) {
        try {
            return new Typeface.Builder(context.getAssets(), "fonts/InstrumentSans.ttf")
                .setFontVariationSettings("'wght' " + weight).setWeight(weight).build();
        } catch (RuntimeException unavailable) {
            return fallback;
        }
    }

    int dp(float size) {
        return Math.round(size * context.getResources().getDisplayMetrics().density);
    }

    TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(bold ? strong : regular);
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
        return new RippleDrawable(ColorStateList.valueOf(0x241d4ed8), rounded(color, radius, stroke), null);
    }

    LinearLayout card() {
        LinearLayout view = column();
        view.setBackground(rounded(PANEL, 12, LINE));
        pad(view, 12, 12);
        return view;
    }

    Button action(String text, boolean primary, Runnable onClick) {
        Button button = control(text, onClick);
        button.setTextColor(primary ? PANEL : INK);
        button.setBackground(touchable(primary ? NAVY : PANEL, 8, primary ? 0 : CONTROL_LINE));
        return button;
    }

    Button heroAction(String label, Runnable onClick) {
        Button button = control(label, onClick);
        button.setTextColor(PANEL);
        button.setBackground(touchable(0x14ffffff, 7, 0x70ffffff));
        return button;
    }

    Button menuAction(String label, Runnable onClick) {
        Button button = control(label, onClick);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setTextColor(INK);
        button.setBackground(touchable(PANEL, 6, 0));
        return button;
    }

    TextView chip(String label, int foreground, int background, int radius) {
        TextView chip = text(label, 12, foreground, true);
        chip.setBackground(rounded(background, radius, 0));
        pad(chip, 8, 4);
        return chip;
    }

    void inline(LinearLayout parent, View view, int marginTop) {
        LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(-2, -2);
        position.topMargin = dp(marginTop);
        parent.addView(view, position);
    }

    LinearLayout option(String label, String count, boolean selected, Runnable onClick) {
        LinearLayout row = row();
        row.setBackground(touchable(selected ? NAVY : PANEL, 6, LINE));
        row.setSelected(selected);
        row.setMinimumHeight(dp(44));
        pad(row, 12, 6);
        TextView name = text(label, 14, selected ? PANEL : INK, true);
        fillRow(row, name, 0);
        if (!count.isEmpty()) {
            row.addView(chip(count, selected ? NAVY : PANEL, selected ? PANEL : NAVY, 20));
        }
        row.setContentDescription(count.isEmpty() ? label : label + ", " + count);
        row.setFocusable(true);
        row.setOnClickListener(view -> onClick.run());
        return row;
    }

    CheckBox filter(String text, boolean checked) {
        CheckBox view = new CheckBox(context);
        view.setText(text);
        view.setTextSize(14);
        view.setTypeface(strong);
        view.setButtonDrawable(null);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(44));
        view.setMinimumHeight(dp(44));
        pad(view, 14, 7);
        view.setChecked(checked);
        filterAppearance(view, checked);
        view.setOnCheckedChangeListener((button, selected) -> filterAppearance(button, selected));
        return view;
    }

    private void filterAppearance(TextView view, boolean selected) {
        view.setTextColor(selected ? PANEL : INK);
        view.setBackground(touchable(selected ? NAVY : PANEL, 40, selected ? NAVY : CONTROL_LINE));
    }

    private Button control(String text, Runnable onClick) {
        Button button = new Button(context);
        button.setText(text);
        button.setTextSize(14);
        button.setTypeface(strong);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setStateListAnimator(null);
        pad(button, 12, 6);
        button.setOnClickListener(ignored -> onClick.run());
        return button;
    }

    EditText input(String hint, String value, boolean singleLine) {
        EditText field = new EditText(context);
        field.setTextColor(INK);
        field.setHintTextColor(MUTED);
        field.setTextSize(15);
        field.setTypeface(regular);
        field.setHint(hint);
        field.setText(value);
        field.setSingleLine(singleLine);
        field.setMinHeight(dp(48));
        field.setBackground(rounded(PANEL, 7, CONTROL_LINE));
        pad(field, 12, 10);
        return field;
    }
}
