package br.com.curriculogamer.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import static br.com.curriculogamer.app.AppUi.*;

/** Consulta a versão publicada e convida o usuário a atualizar o app. */
final class UpdateChecker {
    private static final String SITE = "https://curriculogamer.com.br";
    private static final long CHECK_INTERVAL = 6L * 60 * 60 * 1000;
    private static final long SNOOZE = 24L * 60 * 60 * 1000;

    private final MainActivity app;
    private final SharedPreferences prefs;

    UpdateChecker(MainActivity activity) {
        app = activity;
        prefs = activity.getSharedPreferences("updates", Context.MODE_PRIVATE);
    }

    /** Verifica no máximo a cada 6 horas; o aviso adiado volta no dia seguinte. */
    void checkSoon() {
        long now = System.currentTimeMillis();
        if (now - prefs.getLong("checked_at", 0) < CHECK_INTERVAL && !prefs.contains("pending_version")) return;
        prefs.edit().putLong("checked_at", now).apply();
        app.background(() -> app.api.get("/versao", null), this::offer);
    }

    private void offer(JSONObject release) {
        String latest = MainActivity.value(release, "version");
        String installed = installedVersion();
        if (latest.isEmpty() || installed.isEmpty() || compare(latest, installed) <= 0) {
            prefs.edit().remove("pending_version").apply();
            return;
        }
        prefs.edit().putString("pending_version", latest).apply();
        if (latest.equals(prefs.getString("snoozed_version", ""))
            && System.currentTimeMillis() < prefs.getLong("snoozed_until", 0)) return;
        String link = MainActivity.value(release, "download_url");
        Uri download = Uri.parse(link.startsWith(SITE + "/") ? link : SITE + "/app/android/baixar");
        show(latest, installed, notes(MainActivity.value(release, "notes")), download);
    }

    private void show(String latest, String installed, String notes, Uri download) {
        AppUi ui = app.ui;
        LinearLayout body = ui.column();
        body.setBackground(ui.rounded(PANEL, 28, 0));

        LinearLayout header = ui.column();
        header.setBackground(ui.gradient(28, NAVY, 0xff312e81, ACCENT_2));
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        ui.pad(header, 24, 24);
        header.addView(ui.badgeIcon(R.drawable.ic_sparkle, PANEL, 0x33ffffff, 56));
        TextView title = ui.text("Nova versão disponível", 22, PANEL, true);
        title.setGravity(Gravity.CENTER);
        ui.add(header, title, 14);
        TextView versions = ui.text("Versão " + latest + "  ·  você tem a " + installed, 14, 0xd9ffffff, false);
        versions.setGravity(Gravity.CENTER);
        ui.add(header, versions, 4);
        body.addView(header);

        LinearLayout content = ui.column();
        ui.pad(content, 22, 20);
        ui.add(content, ui.text("Atualize para ter as melhorias e correções mais recentes.", 15, INK, false), 0);
        if (!notes.isEmpty()) {
            TextView detail = ui.text(notes, 14, MUTED, false);
            detail.setLineSpacing(ui.dp(2), 1.05f);
            detail.setMaxLines(6);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            detail.setBackground(ui.rounded(SOFT, 16, 0));
            ui.pad(detail, 14, 12);
            ui.add(content, detail, 12);
        }
        AlertDialog[] dialog = new AlertDialog[1];
        Button update = ui.action("Atualizar agora", true, () -> {
            // Evita repetir o aviso ao voltar do navegador antes de instalar.
            prefs.edit().putString("snoozed_version", latest)
                .putLong("snoozed_until", System.currentTimeMillis() + 60L * 60 * 1000).apply();
            dialog[0].dismiss();
            app.openExternal(download);
        });
        update.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(ui), null, null, null);
        update.setCompoundDrawablePadding(ui.dp(8));
        ui.add(content, update, 18);
        Button later = ui.soft("Depois", MUTED, PANEL, () -> {
            prefs.edit().putString("snoozed_version", latest)
                .putLong("snoozed_until", System.currentTimeMillis() + SNOOZE).apply();
            dialog[0].dismiss();
        });
        ui.add(content, later, 6);
        TextView hint = ui.text("O download abre no navegador. Depois, abra o arquivo para instalar por cima do app atual.",
            12, MUTED, false);
        hint.setGravity(Gravity.CENTER);
        ui.add(content, hint, 8);
        body.addView(content);

        dialog[0] = new AlertDialog.Builder(app).setView(body).setCancelable(false).create();
        dialog[0].setOnShowListener(ignored -> {
            if (dialog[0].getWindow() != null) {
                dialog[0].getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }
        });
        if (!app.isFinishing() && !app.isDestroyed()) dialog[0].show();
    }

    private android.graphics.drawable.Drawable icon(AppUi ui) {
        android.graphics.drawable.Drawable drawable = app.getDrawable(R.drawable.ic_download);
        if (drawable == null) return null;
        drawable = drawable.mutate();
        drawable.setTint(PANEL);
        drawable.setBounds(0, 0, ui.dp(20), ui.dp(20));
        return drawable;
    }

    private String installedVersion() {
        try {
            String name = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
            return name == null ? "" : name;
        } catch (PackageManager.NameNotFoundException error) {
            return "";
        }
    }

    /** Remove a marcação Markdown das notas da Release e a linha de instrução de download. */
    private static String notes(String raw) {
        StringBuilder text = new StringBuilder();
        for (String line : raw.replace("\r", "").split("\n")) {
            String clean = line.replace("**", "").replaceAll("^#+\\s*", "").trim();
            if (clean.startsWith("Baixe ")) continue;
            if (clean.isEmpty()) {
                if (text.length() > 0) text.append('\n');
                continue;
            }
            if (text.length() > 0 && text.charAt(text.length() - 1) != '\n') text.append(' ');
            text.append(clean);
        }
        return text.toString().replaceAll("\n{2,}", "\n").replaceAll(" \n", "\n").trim();
    }

    /** Compara versões numéricas como 2.1.10 e 2.2. */
    static int compare(String left, String right) {
        String[] a = left.split("\\.");
        String[] b = right.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? number(a[i]) : 0;
            int y = i < b.length ? number(b[i]) : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return 0;
    }

    private static int number(String part) {
        String digits = part.replaceAll("\\D.*$", "");
        try {
            return digits.isEmpty() ? 0 : Integer.parseInt(digits);
        } catch (NumberFormatException error) {
            return 0;
        }
    }
}
