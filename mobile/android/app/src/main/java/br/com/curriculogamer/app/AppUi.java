package br.com.curriculogamer.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class AppUi {
    static final int SURFACE = 0xfff5f6fb;
    static final int PANEL = Color.WHITE;
    static final int NAVY = 0xff0f172a;
    static final int INK = 0xff0f172a;
    static final int MUTED = 0xff64748b;
    static final int LINE = 0xffe4e7f0;
    static final int ACCENT = 0xff4f46e5;
    static final int ACCENT_2 = 0xff7c3aed;
    static final int ACCENT_SOFT = 0xffeef0ff;
    static final int SOFT = 0xfff1f3f9;
    static final int SUCCESS = 0xff047857;
    static final int SUCCESS_SOFT = 0xffd1fae5;
    static final int WARNING = 0xffb45309;
    static final int WARNING_SOFT = 0xfffef3c7;
    static final int DANGER = 0xffdc2626;
    static final int DANGER_SOFT = 0xfffee2e2;
    private static final int CONTROL_LINE = 0xffd5d9e5;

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
        return ripple(rounded(color, radius, stroke));
    }

    RippleDrawable ripple(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(0x2a4f46e5), content, null);
    }

    GradientDrawable gradient(int radius, int... colors) {
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        background.setCornerRadius(dp(radius));
        return background;
    }

    LinearLayout card() {
        LinearLayout view = column();
        view.setBackground(rounded(PANEL, 18, LINE));
        view.setElevation(dp(1));
        pad(view, 16, 16);
        return view;
    }

    Button action(String text, boolean primary, Runnable onClick) {
        Button button = control(text, onClick);
        button.setTextColor(primary ? PANEL : INK);
        button.setBackground(primary ? ripple(gradient(14, ACCENT, ACCENT_2)) : touchable(PANEL, 14, CONTROL_LINE));
        return button;
    }

    Button danger(String text, Runnable onClick) {
        Button button = control(text, onClick);
        button.setTextColor(DANGER);
        button.setBackground(touchable(DANGER_SOFT, 14, 0));
        return button;
    }

    Button soft(String text, int foreground, int background, Runnable onClick) {
        Button button = control(text, onClick);
        button.setTextColor(foreground);
        button.setBackground(touchable(background, 14, 0));
        return button;
    }

    ImageView icon(int resource, int tint, int size) {
        ImageView view = new ImageView(context);
        view.setImageResource(resource);
        view.setColorFilter(tint);
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return view;
    }

    /** Ícone dentro de um círculo colorido, usado nos atalhos do painel. */
    ImageView badgeIcon(int resource, int tint, int background, int size) {
        ImageView view = icon(resource, tint, size);
        view.setBackground(rounded(background, size / 2 - 2, 0));
        int inset = Math.round(size * .24f);
        view.setPadding(dp(inset), dp(inset), dp(inset), dp(inset));
        return view;
    }

    ImageView iconButton(int resource, String description, Runnable onClick) {
        ImageView view = icon(resource, INK, 44);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        view.setContentDescription(description);
        view.setBackground(touchable(SOFT, 22, 0));
        view.setPadding(dp(11), dp(11), dp(11), dp(11));
        view.setFocusable(true);
        view.setClickable(true);
        view.setOnClickListener(ignored -> onClick.run());
        return view;
    }

    TextView pill(String label, int foreground, int background) {
        TextView chip = text(label, 12, foreground, true);
        chip.setBackground(rounded(background, 20, 0));
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        return chip;
    }

    TextView sectionLabel(String label) {
        TextView view = text(label.toUpperCase(java.util.Locale.ROOT), 12, MUTED, true);
        view.setLetterSpacing(0.08f);
        return view;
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
        row.setBackground(selected ? ripple(gradient(12, ACCENT, ACCENT_2)) : touchable(PANEL, 12, LINE));
        row.setSelected(selected);
        row.setMinimumHeight(dp(44));
        pad(row, 12, 6);
        TextView name = text(label, 14, selected ? PANEL : INK, true);
        fillRow(row, name, 0);
        if (!count.isEmpty()) {
            row.addView(chip(count, selected ? ACCENT : PANEL, selected ? PANEL : ACCENT, 20));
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
        view.setBackground(selected ? ripple(gradient(40, ACCENT, ACCENT_2)) : touchable(PANEL, 40, CONTROL_LINE));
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
        field.setMinHeight(dp(50));
        StateListDrawable states = new StateListDrawable();
        GradientDrawable focused = rounded(PANEL, 12, 0);
        focused.setStroke(dp(2), ACCENT);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, rounded(SOFT, 12, LINE));
        field.setBackground(states);
        pad(field, 14, 11);
        return field;
    }
}
