package br.com.curriculogamer.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Html;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Base64;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntFunction;

import static br.com.curriculogamer.app.AppUi.*;

public class MainActivity extends Activity {
    private enum Screen {
        CATALOG("Catálogo"), RESUME("Currículo"), BACKLOG("Backlog"), COLLECTION("Coleção"), ACCOUNT("Conta");

        final String label;

        Screen(String label) {
            this.label = label;
        }
    }

    private static final String[] STATUS = {"nao_joguei", "quero_jogar", "joguei", "finalizei", "cem_por_cento"};
    private static final String[] STATUS_LABELS = {"Não joguei", "Quero jogar", "Joguei", "Finalizei", "100%"};
    private static final String[] COLLECTIONS = {"jogos", "consoles", "acessorios"};
    private static final String[] COLLECTION_LABELS = {"Jogos", "Consoles", "Acessórios"};
    private final ApiClient api = new ApiClient();
    private final ExecutorService requests = Executors.newFixedThreadPool(2);
    private final ExecutorService images = Executors.newFixedThreadPool(3);
    private final Map<ImageView, String> pendingPosters = new LinkedHashMap<>();
    private final LruCache<String, Bitmap> covers = new LruCache<>(12 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap image) {
            return image.getAllocationByteCount();
        }
    };

    private AppUi ui;
    private SessionStore session;
    private ScrollView scroll;
    private LinearLayout content;
    private LinearLayout tabs;
    private ImageView accountPicture;
    private Screen screen = Screen.CATALOG;
    private String token;
    private boolean exchangePending;
    private int generation;
    private int savingGeneration = -1;
    private JSONObject openGame;
    private String query = "";
    private boolean subtitles;
    private boolean dubbed;
    private int resumeStatus = 4;
    private int collectionKind;
    private Bitmap heroImage;
    private LinearLayout catalogListing;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new AppUi(this);
        session = new SessionStore(this);
        token = session.read("token");
        if (state != null) {
            screen = Screen.valueOf(state.getString("screen", Screen.CATALOG.name()));
            query = state.getString("query", "");
            subtitles = state.getBoolean("subtitles");
            dubbed = state.getBoolean("dubbed");
            resumeStatus = state.getInt("resume_status", 4);
            collectionKind = state.getInt("collection_kind", 0);
        }
        createWindow();
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        show(screen);
        if (token != null && screen != Screen.ACCOUNT) refreshHeaderAvatar();
        receiveLogin(getIntent());
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("screen", screen.name());
        state.putString("query", query);
        state.putBoolean("subtitles", subtitles);
        state.putBoolean("dubbed", dubbed);
        state.putInt("resume_status", resumeStatus);
        state.putInt("collection_kind", collectionKind);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        receiveLogin(intent);
    }

    @Override
    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // Android 13+ usa o callback registrado em onCreate.
        if (Build.VERSION.SDK_INT < 33) goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        requests.shutdownNow();
        images.shutdownNow();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    private void createWindow() {
        LinearLayout root = ui.column();
        root.setBackgroundColor(PANEL);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets padding = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                Insets keyboard = insets.getInsets(WindowInsets.Type.ime());
                view.setPadding(padding.left, padding.top, padding.right, Math.max(padding.bottom, keyboard.bottom));
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });

        FrameLayout header = new FrameLayout(this);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.marca);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams logoPosition = new FrameLayout.LayoutParams(
            ui.dp(84), ui.dp(50), Gravity.START | Gravity.CENTER_VERTICAL);
        logoPosition.setMarginStart(ui.dp(14));
        header.addView(logo, logoPosition);
        ImageView wordmark = new ImageView(this);
        wordmark.setContentDescription("Currículo Gamer");
        wordmark.setImageBitmap(readBrandImage("nome.png"));
        wordmark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        header.addView(wordmark, new FrameLayout.LayoutParams(ui.dp(84), ui.dp(46), Gravity.CENTER));
        accountPicture = new ImageView(this);
        accountPicture.setBackground(ui.touchable(SOFT, 24, LINE));
        accountPicture.setClipToOutline(true);
        accountPicture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        accountPicture.setContentDescription("Conta");
        accountPicture.setFocusable(true);
        accountPicture.setOnClickListener(view -> show(Screen.ACCOUNT));
        resetHeaderAvatar();
        FrameLayout.LayoutParams accountPosition = new FrameLayout.LayoutParams(
            ui.dp(48), ui.dp(48), Gravity.END | Gravity.CENTER_VERTICAL);
        accountPosition.setMarginEnd(ui.dp(14));
        header.addView(accountPicture, accountPosition);
        root.addView(header, new LinearLayout.LayoutParams(-1, ui.dp(64)));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFocusableInTouchMode(true);
        scroll.setBackgroundColor(SURFACE);
        scroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> loadVisiblePosters());
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        View divider = new View(this);
        divider.setBackgroundColor(LINE);
        root.addView(divider, new LinearLayout.LayoutParams(-1, ui.dp(1)));
        tabs = ui.row();
        tabs.setBackgroundColor(PANEL);
        ui.pad(tabs, 5, 5);
        root.addView(tabs, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 30) {
            int lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS |
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) controller.setSystemBarsAppearance(lightBars, lightBars);
        } else {
            getWindow().setStatusBarColor(PANEL);
            getWindow().setNavigationBarColor(PANEL);
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        root.requestApplyInsets();
    }

    private void goBack() {
        if (openGame != null) {
            show(screen);
        } else if (screen != Screen.CATALOG) {
            show(Screen.CATALOG);
        } else {
            finish();
        }
    }

    private void newContent() {
        generation++;
        pendingPosters.clear();
        catalogListing = null;
        scroll.removeAllViews();
        content = ui.column();
        ui.pad(content, 16, 14);
        scroll.addView(content);
        scroll.requestFocus();
        scroll.scrollTo(0, 0);
    }

    private void show(Screen target) {
        screen = target;
        openGame = null;
        newContent();
        tabs.removeAllViews();
        for (Screen tab : new Screen[]{Screen.CATALOG, Screen.RESUME, Screen.BACKLOG, Screen.COLLECTION}) {
            Button button = ui.navigation(tab.label, tab == screen, () -> show(tab));
            ui.fillRow(tabs, button, 3);
        }

        if (screen == Screen.CATALOG) {
            catalog();
            return;
        }
        title(content, screen.label);
        if (token == null) {
            showLogin(content);
            return;
        }
        switch (screen) {
            case RESUME -> resume();
            case BACKLOG -> backlog();
            case COLLECTION -> collection();
            case ACCOUNT -> account();
            default -> { }
        }
    }

    private void catalog() {
        ui.pad(content, 0, 0);
        ui.add(content, hero(), 0);
        catalogListing = ui.column();
        catalogListing.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(20));
        catalogListing.addOnLayoutChangeListener((view, left, top, right, bottom,
            oldLeft, oldTop, oldRight, oldBottom) -> loadVisiblePosters());
        ui.add(content, catalogListing, 0);
        LinearLayout filters = ui.card();
        ui.add(filters, ui.text("Buscar", 15, INK, true), 0);
        EditText search = ui.input("Nome, estúdio, plataforma ou marcador", query, true);
        search.setContentDescription("Buscar jogos");
        search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        CheckBox subtitled = ui.filter("Legendado", subtitles);
        CheckBox dubbedControl = ui.filter("Dublado", dubbed);
        Runnable apply = () -> {
            query = search.getText().toString().trim();
            subtitles = subtitled.isChecked();
            dubbed = dubbedControl.isChecked();
            InputMethodManager keyboard = getSystemService(InputMethodManager.class);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
            show(Screen.CATALOG);
            scrollToCatalog();
        };
        search.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            apply.run();
            return true;
        });
        ui.add(filters, search, 6);
        LinearLayout languages = ui.row();
        languages.addView(subtitled);
        LinearLayout.LayoutParams languagePosition = new LinearLayout.LayoutParams(-2, -2);
        languagePosition.setMarginStart(ui.dp(8));
        languages.addView(dubbedControl, languagePosition);
        ui.add(filters, languages, 8);
        LinearLayout.LayoutParams applyPosition = new LinearLayout.LayoutParams(-2, -2);
        applyPosition.topMargin = ui.dp(10);
        filters.addView(ui.action("Aplicar filtros", true, apply), applyPosition);
        ui.add(catalogListing, filters, 0);
        loadPage(catalogListing, page -> api.catalogPath(query, subtitles, dubbed, page), null, null,
            this::posterCard, "Nenhum jogo encontrado.", 1);
    }

    private void scrollToCatalog() {
        LinearLayout listing = catalogListing;
        if (listing == null) return;
        if (listing.isLaidOut()) {
            scroll.smoothScrollTo(0, listing.getTop());
        } else {
            listing.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                           int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    view.removeOnLayoutChangeListener(this);
                    if (listing == catalogListing) scroll.smoothScrollTo(0, top);
                }
            });
        }
    }

    private View hero() {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(NAVY);
        if (heroImage == null) heroImage = readBrandImage("hero.png");
        if (heroImage != null) {
            ImageView cover = new ImageView(this);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(heroImage);
            cover.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            frame.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        }
        LinearLayout copy = ui.column();
        copy.setGravity(Gravity.CENTER_VERTICAL);
        copy.setMinimumHeight(ui.dp(320));
        ui.pad(copy, 16, 26);
        copy.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xb3000000, 0x55000000, 0xa6000000}));
        ui.add(copy, ui.text("Bem-vindo ao\nCurrículo Gamer", 34, PANEL, true), 0);
        ui.add(copy, ui.text("Sua plataforma para jogos, conquistas e Currículo Gamer.", 17, PANEL, false), 18);
        LinearLayout actions = ui.row();
        ui.fillRow(actions, ui.heroAction("Meu Currículo", () -> show(Screen.RESUME)), 0);
        ui.fillRow(actions, ui.heroAction("Explorar jogos", this::scrollToCatalog), 12);
        ui.add(copy, actions, 24);
        frame.addView(copy, new FrameLayout.LayoutParams(-1, -2));
        return frame;
    }

    private Bitmap readBrandImage(String name) {
        try (InputStream input = getAssets().open(name)) {
            return BitmapFactory.decodeStream(input);
        } catch (java.io.IOException unavailable) {
            return null;
        }
    }

    private void resume() {
        LinearLayout filters = ui.row();
        for (int i = 1; i < STATUS.length; i++) {
            int selected = i;
            ui.fillRow(filters, ui.action(STATUS_LABELS[i], resumeStatus == i, () -> {
                resumeStatus = selected;
                show(Screen.RESUME);
            }), i == 1 ? 0 : 5);
        }
        ui.add(content, filters, 12);
        loadPage(content, page -> "/conta/curriculo?status=" + STATUS[resumeStatus] + "&page=" + page,
            token, "games", this::gameRow, "Nenhum jogo com esse status.", 1);
    }

    private void backlog() {
        LinearLayout target = content;
        View waiting = progress(target);
        runScreen(() -> api.get("/conta/backlog", token), data -> {
            target.removeView(waiting);
            JSONArray entries = data.optJSONArray("items");
            if (entries == null || entries.length() == 0) {
                ui.add(target, ui.text("Seu backlog está vazio.", 16, MUTED, false), 12);
                return;
            }
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.optJSONObject(i);
                if (entry == null || entry.optJSONObject("game") == null) continue;
                gameRow(target, entry.optJSONObject("game"));
                if (entries.length() > 1) backlogOrder(target, entries, i);
            }
        }, error -> {
            target.removeView(waiting);
            error(target, error, () -> show(Screen.BACKLOG));
        });
    }

    private void backlogOrder(LinearLayout target, JSONArray entries, int index) {
        LinearLayout controls = ui.row();
        if (index > 0) ui.fillRow(controls,
            ui.action("Subir na fila", false, () -> moveBacklog(entries, index, index - 1)), 0);
        if (index + 1 < entries.length()) ui.fillRow(controls,
            ui.action("Descer na fila", false, () -> moveBacklog(entries, index, index + 1)), 6);
        ui.add(target, controls, 4);
    }

    private void moveBacklog(JSONArray entries, int from, int to) {
        JSONArray games = new JSONArray();
        try {
            for (int i = 0; i < entries.length(); i++) {
                int index = i == from ? to : i == to ? from : i;
                games.put(entries.getJSONObject(index).getJSONObject("game").getInt("id"));
            }
            mutate("PUT", "/conta/backlog/ordem", json("game_ids", games), () -> show(Screen.BACKLOG));
        } catch (JSONException error) {
            toast("Não foi possível ler a ordem do backlog.");
        }
    }

    private void collection() {
        LinearLayout categories = ui.row();
        for (int i = 0; i < COLLECTIONS.length; i++) {
            int selected = i;
            ui.fillRow(categories, ui.action(COLLECTION_LABELS[i], collectionKind == i, () -> {
                collectionKind = selected;
                show(Screen.COLLECTION);
            }), i == 0 ? 0 : 7);
        }
        ui.add(content, categories, 12);
        loadPage(content, page -> "/conta/colecao/" + COLLECTIONS[collectionKind] + "?page=" + page,
            token, "items", this::collectionRow, "Esta parte da sua coleção está vazia.", 1);
    }

    private void account() {
        LinearLayout target = content;
        View waiting = progress(target);
        runScreen(() -> api.get("/conta", token), data -> {
            target.removeView(waiting);
            JSONObject user = data.optJSONObject("user");
            loadArtwork(accountPicture, value(user, "avatar_url"));
            LinearLayout card = ui.card();
            ui.add(card, ui.text(value(user, "name"), 20, INK, true), 0);
            ui.add(card, ui.text(value(user, "email"), 15, MUTED, false), 3);
            ui.add(card, ui.action("Sair do aplicativo", false, () ->
                mutate("DELETE", "/conta/sessao", null, () -> {
                    forgetToken();
                    show(Screen.ACCOUNT);
                })), 12);
            ui.add(target, card, 12);
        }, failure -> {
            target.removeView(waiting);
            error(target, failure, () -> show(Screen.ACCOUNT));
        });
    }

    private void showLogin(LinearLayout target) {
        LinearLayout card = ui.card();
        LinearLayout feedback = ui.column();
        ui.add(card, ui.text("Use a mesma conta Google do seu Currículo Gamer.", 16, INK, false), 0);
        ui.add(card, ui.action("Entrar com Google", true, () -> startLogin(feedback)), 12);
        ui.add(card, feedback, 0);
        ui.add(target, card, 12);
    }

    private void startLogin(LinearLayout target) {
        if (savingGeneration == generation) return;
        target.removeAllViews();
        try {
            SecureRandom random = new SecureRandom();
            byte[] bytes = new byte[32];
            random.nextBytes(bytes);
            String verifier = base64(bytes);
            random.nextBytes(bytes);
            String state = base64(bytes);
            String challenge = base64(MessageDigest.getInstance("SHA-256")
                .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            Uri destination = api.loginUrl(getPackageName(), state, challenge);
            View waiting = progress(target);
            savingGeneration = generation;
            runScreen(() -> {
                api.checkLogin(destination.toString());
                return new JSONObject();
            }, ignored -> {
                savingGeneration = -1;
                target.removeView(waiting);
                try {
                    session.write("pending_login", json("state", state, "verifier", verifier).toString());
                    openExternal(destination);
                } catch (Exception error) {
                    toast("Não foi possível preparar a autorização da conta.");
                }
            }, failure -> {
                savingGeneration = -1;
                target.removeView(waiting);
                if (failure instanceof ApiClient.HttpError http && http.status == 404) {
                    message(target, "O login do aplicativo ainda não está disponível no servidor.", () -> startLogin(target));
                } else {
                    error(target, failure, () -> startLogin(target));
                }
            });
        } catch (Exception exception) {
            toast("Não foi possível iniciar o login com Google.");
        }
    }

    private void receiveLogin(Intent intent) {
        Uri uri = intent.getData();
        if (uri == null || !getPackageName().equals(uri.getScheme()) || !"oauth".equals(uri.getHost())
            || exchangePending) return;

        String pending = session.read("pending_login");
        if (pending == null) return;
        try {
            JSONObject authorization = new JSONObject(pending);
            String state = uri.getQueryParameter("state");
            String code = uri.getQueryParameter("code");
            if (!authorization.getString("state").equals(state) || code == null) return;
            String verifier = authorization.getString("verifier");
            exchangePending = true;
            requests.execute(() -> {
                try {
                    JSONObject data = api.request("POST", "/sessao", null, json("code", code, "verifier", verifier));
                    String accessToken = data.getString("token");
                    session.write("token", accessToken);
                    session.remove("pending_login");
                    runOnUiThread(() -> {
                        if (isDestroyed()) return;
                        exchangePending = false;
                        token = accessToken;
                        show(Screen.ACCOUNT);
                    });
                } catch (Exception error) {
                    runOnUiThread(() -> {
                        if (isDestroyed()) return;
                        exchangePending = false;
                        toast("Não foi possível concluir o login. Tente novamente.");
                    });
                }
            });
        } catch (JSONException error) {
            session.remove("pending_login");
        }
    }

    private void loadPage(LinearLayout target, IntFunction<String> path, String auth, String container,
                          BiConsumer<LinearLayout, JSONObject> render, String empty, int page) {
        View waiting = progress(target);
        String endpoint = path.apply(page);
        runScreen(() -> endpoint.startsWith("/catalogo?") ? api.catalog(endpoint) : api.get(endpoint, auth), response -> {
            target.removeView(waiting);
            JSONObject paginator = container == null ? response : response.optJSONObject(container);
            JSONArray rows = paginator == null ? null : paginator.optJSONArray("data");
            if (rows == null || rows.length() == 0) {
                if (page == 1) ui.add(target, ui.text(empty, 16, MUTED, false), 12);
                return;
            }
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row != null) render.accept(target, row);
            }
            if (page < paginator.optInt("last_page", 1)) {
                Button more = ui.action("Carregar mais", false, () -> {
                    target.removeView(target.getChildAt(target.getChildCount() - 1));
                    loadPage(target, path, auth, container, render, empty, page + 1);
                });
                ui.add(target, more, 12);
            }
        }, failure -> {
            target.removeView(waiting);
            error(target, failure, () -> show(screen));
        });
    }

    private void gameRow(LinearLayout parent, JSONObject game) {
        String name = value(game, "name");
        LinearLayout row = imageRow(name, value(game, "cover_url"));
        LinearLayout info = (LinearLayout) row.getChildAt(1);
        String platforms = joined(game.optJSONArray("platforms"), "name");
        if (!platforms.isEmpty()) ui.add(info, ui.text(platforms, 13, MUTED, false), 4);
        String score = value(game, "overall_score");
        if (!score.isEmpty()) ui.add(info, ui.text("Nota " + score, 13, ACCENT, true), 5);
        addLanguage(info, game);
        row.setBackground(ui.touchable(PANEL, 14, LINE));
        row.setFocusable(true);
        row.setOnClickListener(view -> detail(game));
        ui.add(parent, row, 10);
    }

    private void posterCard(LinearLayout parent, JSONObject game) {
        String name = value(game, "name");
        FrameLayout poster = new FrameLayout(this);
        poster.setBackground(ui.touchable(NAVY, 16, 0));
        poster.setClipToOutline(true);
        poster.setContentDescription(name);
        poster.setFocusable(true);
        poster.setOnClickListener(view -> detail(game));

        ImageView art = coverView("");
        art.setBackgroundColor(NAVY);
        poster.addView(art, new FrameLayout.LayoutParams(-1, -1));
        String url = value(game, "cover_url");
        if (!url.isEmpty()) pendingPosters.put(art, url);

        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{0xf2000000, 0x55000000, 0x00000000}));
        poster.addView(shade, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout caption = ui.column();
        ui.pad(caption, 16, 16);
        TextView title = ui.text(name, 22, PANEL, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        ui.add(caption, title, 0);
        String description = Html.fromHtml(value(game, "description"), Html.FROM_HTML_MODE_LEGACY).toString().trim();
        if (!description.isEmpty()) {
            TextView excerpt = ui.text(description, 14, 0xfff0f9ff, false);
            excerpt.setMaxLines(3);
            excerpt.setEllipsize(TextUtils.TruncateAt.END);
            ui.add(caption, excerpt, 4);
        }
        poster.addView(caption, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        double score = game.optDouble("overall_score");
        if (Double.isFinite(score)) {
            LinearLayout badge = ui.row();
            badge.setBackground(ui.rounded(PANEL, 8, 0));
            ui.pad(badge, 7, 5);
            badge.addView(ui.text("Nota Geral", 11, INK, true));
            TextView number = ui.text(String.format(Locale.forLanguageTag("pt-BR"), "%.2f", score), 13, PANEL, true);
            int scoreColor = score >= 7.5 ? 0xff166534 : score >= 5 ? 0xff92400e : 0xff991b1b;
            number.setBackground(ui.rounded(scoreColor, 5, 0));
            ui.pad(number, 5, 3);
            LinearLayout.LayoutParams numberPosition = new LinearLayout.LayoutParams(-2, -2);
            numberPosition.setMarginStart(ui.dp(6));
            badge.addView(number, numberPosition);
            FrameLayout.LayoutParams badgePosition = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            badgePosition.topMargin = ui.dp(12);
            badgePosition.setMarginEnd(ui.dp(12));
            poster.addView(badge, badgePosition);
        }

        int width = getResources().getConfiguration().screenWidthDp - 32;
        int height = Math.max(240, Math.min(460, Math.round(width * 1.25f)));
        parent.addView(poster, withMargin(ui.dp(height), 14));
    }

    private void loadVisiblePosters() {
        Rect visible = new Rect();
        Iterator<Map.Entry<ImageView, String>> pending = pendingPosters.entrySet().iterator();
        while (pending.hasNext()) {
            Map.Entry<ImageView, String> entry = pending.next();
            ImageView image = entry.getKey();
            if (!image.isAttachedToWindow() || !image.getGlobalVisibleRect(visible)) continue;
            loadArtwork(image, entry.getValue());
            pending.remove();
        }
    }

    private void collectionRow(LinearLayout parent, JSONObject item) {
        LinearLayout row = imageRow(value(item, "title"), value(item, "image"));
        LinearLayout info = (LinearLayout) row.getChildAt(1);
        String platforms = joined(item.optJSONArray("platforms"), "name");
        String badges = joined(item.optJSONArray("badges"), null);
        if (!platforms.isEmpty()) ui.add(info, ui.text(platforms, 13, MUTED, false), 4);
        if (!badges.isEmpty()) ui.add(info, ui.text(badges, 13, ACCENT, false), 4);
        if (item.optInt("quantity", 1) > 1) {
            ui.add(info, ui.text(item.optInt("quantity") + " unidades", 13, MUTED, false), 4);
        }
        ui.add(parent, row, 10);
    }

    private LinearLayout imageRow(String title, String url) {
        LinearLayout row = ui.row();
        row.setBackground(ui.rounded(PANEL, 14, LINE));
        ui.pad(row, 10, 10);
        ImageView image = coverView(url);
        row.addView(image, new LinearLayout.LayoutParams(ui.dp(69), ui.dp(89)));
        LinearLayout info = ui.column();
        ui.fillRow(row, info, 12);
        ui.add(info, ui.text(title, 17, INK, true), 0);
        return row;
    }

    private void detail(JSONObject game) {
        openGame = game;
        newContent();
        LinearLayout target = content;
        ui.add(target, ui.action("Voltar", false, this::goBack), 0);
        if (token == null) {
            gameDetails(target, game);
            showLogin(target);
            return;
        }
        View waiting = progress(target);
        runScreen(() -> api.get(gamePath(game), token), data -> {
            target.removeView(waiting);
            JSONObject details = data.optJSONObject("game");
            if (details == null) details = game;
            gameDetails(target, details);
            gameActions(target, details, data);
        }, failure -> {
            target.removeView(waiting);
            gameDetails(target, game);
            error(target, failure, () -> detail(game));
        });
    }

    private void gameDetails(LinearLayout target, JSONObject game) {
        ImageView image = coverView(value(game, "cover_url"));
        target.addView(image, withMargin(ui.dp(220), 12));
        title(target, value(game, "name"));
        addLanguage(target, game);
        String platforms = joined(game.optJSONArray("platforms"), "name");
        if (!platforms.isEmpty()) ui.add(target, ui.text(platforms, 14, ACCENT, true), 6);
        String description = Html.fromHtml(value(game, "description"), Html.FROM_HTML_MODE_LEGACY).toString().trim();
        if (!description.isEmpty()) ui.add(target, ui.text(description, 16, INK, false), 12);
    }

    private void gameActions(LinearLayout target, JSONObject game, JSONObject data) {
        String path = gamePath(game);
        boolean backlogged = data.optBoolean("isBacklogged");
        ui.add(target, ui.action(backlogged ? "Remover do backlog" : "Adicionar ao backlog", !backlogged,
            () -> mutate(backlogged ? "DELETE" : "POST", path + "/backlog", null, () -> detail(game))), 14);
        JSONObject statuses = data.optJSONObject("myPlatformStatuses");
        JSONArray platforms = game.optJSONArray("platforms");
        if (platforms != null && platforms.length() > 0) {
            title(target, "Meu progresso");
            for (int i = 0; i < platforms.length(); i++) {
                JSONObject platform = platforms.optJSONObject(i);
                if (platform != null) progressChoice(target, game, platform, statuses);
            }
        }
        JSONObject info = data.optJSONObject("myInfo");
        ui.add(target, ui.action("Minhas informações", false, () -> editInfo(game, info)), 10);

        JSONArray links = game.optJSONArray("external_links");
        if (links != null) {
            for (int i = 0; i < links.length(); i++) {
                JSONObject link = links.optJSONObject(i);
                if (link == null) continue;
                Uri uri = Uri.parse(value(link, "url"));
                if ("https".equals(uri.getScheme()) && uri.getHost() != null) {
                    ui.add(target, ui.action(value(link, "label"), false, () -> openExternal(uri)), 8);
                }
            }
        }
    }

    private void progressChoice(LinearLayout target, JSONObject game, JSONObject platform, JSONObject statuses) {
        int platformId = platform.optInt("id");
        String previous = value(statuses, Integer.toString(platformId));
        int current = Arrays.asList(STATUS).indexOf(previous);
        int checked = Math.max(0, current);
        ui.add(target, ui.action(value(platform, "name") + " · " + STATUS_LABELS[checked], false, () ->
            new AlertDialog.Builder(this)
                .setTitle(value(platform, "name"))
                .setSingleChoiceItems(STATUS_LABELS, checked, (dialog, option) -> {
                    dialog.dismiss();
                    mutate("POST", gamePath(game) + "/plataformas/" + platformId + "/status",
                        json("status", STATUS[option]), () -> detail(game));
                })
                .setNegativeButton("Cancelar", null)
                .show()), 8);
    }

    private void editInfo(JSONObject game, JSONObject info) {
        LinearLayout form = ui.column();
        ui.pad(form, 18, 5);
        EditText score = number(form, "Sua nota de 0 a 10", value(info, "score"));
        EditText difficulty = number(form, "Dificuldade de 0 a 10", value(info, "difficulty"));
        EditText hours = number(form, "Horas jogadas", value(info, "gameplay_hours"));
        EditText notes = ui.input("Suas considerações", value(info, "notes"), false);
        notes.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10000)});
        ui.add(form, notes, 8);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Minhas informações")
            .setView(form).setNegativeButton("Cancelar", null).setPositiveButton("Salvar", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                JSONObject payload = json(
                    "score", numberValue(score, 10),
                    "difficulty", numberValue(difficulty, 10),
                    "gameplay_hours", numberValue(hours, Integer.MAX_VALUE),
                    "notes", notes.getText().toString().trim());
                dialog.dismiss();
                mutate("POST", gamePath(game) + "/minhas-informacoes", payload, () -> detail(game));
            } catch (NumberFormatException error) {
                toast("Confira os números informados.");
            }
        }));
        dialog.show();
    }

    private EditText number(LinearLayout parent, String label, String value) {
        ui.add(parent, ui.text(label, 14, INK, false), 8);
        EditText field = ui.input(label, value, true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        ui.add(parent, field, 3);
        return field;
    }

    private Object numberValue(EditText field, int max) {
        String value = field.getText().toString().trim();
        if (value.isEmpty()) return JSONObject.NULL;
        int number = Integer.parseInt(value);
        if (number < 0 || number > max) throw new NumberFormatException();
        return number;
    }

    private void title(LinearLayout target, String name) {
        ui.add(target, ui.text(name, 23, INK, true), 12);
    }

    private void addLanguage(LinearLayout target, JSONObject game) {
        List<String> badges = new ArrayList<>();
        if (game.optBoolean("ptbr_subtitled")) badges.add("Legendado");
        if (game.optBoolean("ptbr_dubbed")) badges.add("Dublado");
        if (!badges.isEmpty()) ui.add(target, ui.text("PT-BR · " + String.join(" · ", badges), 13, ACCENT, true), 5);
    }

    private ImageView coverView(String path) {
        ImageView image = new ImageView(this);
        image.setBackground(ui.rounded(SOFT, 10, 0));
        image.setClipToOutline(true);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        loadArtwork(image, path);
        return image;
    }

    private void resetHeaderAvatar() {
        accountPicture.setTag(null);
        accountPicture.setImageResource(android.R.drawable.ic_menu_myplaces);
        accountPicture.setColorFilter(INK);
        ui.pad(accountPicture, 12, 12);
    }

    private void refreshHeaderAvatar() {
        String credential = token;
        requests.execute(() -> {
            try {
                JSONObject user = api.get("/conta", credential).optJSONObject("user");
                String avatar = value(user, "avatar_url");
                runOnUiThread(() -> {
                    if (!isDestroyed() && credential.equals(token)) loadArtwork(accountPicture, avatar);
                });
            } catch (Exception unavailable) {
                // O botão de conta continua disponível com o ícone padrão.
            }
        });
    }

    private void loadArtwork(ImageView image, String path) {
        if (path.isEmpty()) return;
        if (path.startsWith("/") && !path.startsWith("//")) path = "https://curriculogamer.com.br" + path;
        Uri url = Uri.parse(path);
        if (!"https".equals(url.getScheme()) || url.getHost() == null) return;
        String key = path;
        image.setTag(key);
        Bitmap found = covers.get(key);
        if (found != null) {
            displayArtwork(image, found);
            return;
        }
        images.execute(() -> {
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(key).openConnection();
                connection.setConnectTimeout(6000);
                connection.setReadTimeout(6000);
                connection.setInstanceFollowRedirects(false);
                try (InputStream input = connection.getInputStream()) {
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inSampleSize = 2;
                    Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
                    if (bitmap != null) {
                        covers.put(key, bitmap);
                        runOnUiThread(() -> {
                            if (!isDestroyed() && key.equals(image.getTag())) displayArtwork(image, bitmap);
                        });
                    }
                } finally {
                    connection.disconnect();
                }
            } catch (Exception ignored) {
                // Capas indisponíveis mantêm o cartão legível.
            }
        });
    }

    private void displayArtwork(ImageView image, Bitmap bitmap) {
        image.clearColorFilter();
        ui.pad(image, 0, 0);
        image.setImageBitmap(bitmap);
    }

    private LinearLayout.LayoutParams withMargin(int height, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, height);
        params.topMargin = ui.dp(margin);
        return params;
    }

    private View progress(LinearLayout target) {
        ProgressBar indicator = new ProgressBar(this);
        indicator.setContentDescription("Carregando");
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34));
        params.gravity = Gravity.CENTER_HORIZONTAL;
        params.topMargin = ui.dp(20);
        target.addView(indicator, params);
        return indicator;
    }

    private void mutate(String method, String path, JSONObject data, Runnable done) {
        if (savingGeneration == generation) return;
        savingGeneration = generation;
        String credential = token;
        View waiting = progress(content);
        LinearLayout target = content;
        runScreen(() -> api.request(method, path, credential, data), ignored -> {
            savingGeneration = -1;
            target.removeView(waiting);
            done.run();
        }, failure -> {
            savingGeneration = -1;
            target.removeView(waiting);
            error(target, failure, () -> mutate(method, path, data, done));
        });
    }

    private void runScreen(Callable<JSONObject> work, Consumer<JSONObject> success, Consumer<Exception> failure) {
        int current = generation;
        requests.execute(() -> {
            try {
                JSONObject data = work.call();
                runOnUiThread(() -> {
                    if (!isDestroyed() && current == generation) success.accept(data);
                });
            } catch (Exception exception) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && current == generation) failure.accept(exception);
                });
            }
        });
    }

    private void error(LinearLayout target, Exception failure, Runnable retry) {
        if (failure instanceof ApiClient.HttpError http && http.status == 401 && token != null) {
            forgetToken();
            toast("Sua sessão expirou. Entre novamente.");
            show(Screen.ACCOUNT);
            return;
        }
        String message = failure instanceof ApiClient.HttpError ? failure.getMessage()
            : "Não foi possível conectar ao Currículo Gamer.";
        message(target, message, retry);
    }

    private void message(LinearLayout target, String message, Runnable retry) {
        LinearLayout status = ui.card();
        ui.add(status, ui.text(message, 15, INK, false), 0);
        ui.add(status, ui.action("Tentar novamente", false, () -> {
            target.removeView(status);
            retry.run();
        }), 8);
        ui.add(target, status, 10);
    }

    private void openExternal(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException error) {
            toast("Não há um navegador disponível para abrir este link.");
        }
    }

    private void forgetToken() {
        resetHeaderAvatar();
        token = null;
        session.remove("token");
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private static String gamePath(JSONObject game) {
        return "/conta/jogos/" + game.optInt("id");
    }

    private static String value(JSONObject object, String name) {
        return object == null || object.isNull(name) ? "" : object.optString(name, "");
    }

    private static String joined(JSONArray list, String key) {
        if (list == null) return "";
        List<String> values = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) {
            String item = key == null ? list.optString(i, "") : value(list.optJSONObject(i), key);
            if (!TextUtils.isEmpty(item)) values.add(item);
        }
        return TextUtils.join(" · ", values);
    }

    private static JSONObject json(Object... fields) {
        JSONObject result = new JSONObject();
        try {
            for (int i = 0; i < fields.length; i += 2) result.put((String) fields[i], fields[i + 1]);
        } catch (JSONException error) {
            throw new IllegalArgumentException(error);
        }
        return result;
    }

    private static String base64(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
    }
}
