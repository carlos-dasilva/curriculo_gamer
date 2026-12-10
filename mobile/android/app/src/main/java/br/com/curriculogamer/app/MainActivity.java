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
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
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
import java.text.Collator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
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
    enum Screen {
        CATALOG("Catálogo"), RESUME("Currículo"), BACKLOG("Backlog"), COLLECTION("Coleção"), ACCOUNT("Conta"),
        ADMIN("Painel Admin");

        final String label;

        Screen(String label) {
            this.label = label;
        }
    }

    private static final String[] STATUS = {"nao_joguei", "quero_jogar", "joguei", "finalizei", "cem_por_cento"};
    private static final String[] STATUS_LABELS = {"Não joguei", "Quero jogar", "Joguei", "Finalizei", "100%"};
    private static final String[] RESUME_LABELS = {"", "Quero Jogar", "Joguei", "Finalizei", "Fiz 100%"};
    private static final String SITE = "https://curriculogamer.com.br";
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final String[] COLLECTIONS = {"jogos", "consoles", "acessorios"};
    private static final String[] COLLECTION_LABELS = {"Jogos", "Consoles", "Acessórios"};
    final ApiClient api = new ApiClient();
    private final ExecutorService requests = Executors.newFixedThreadPool(2);
    private final ExecutorService images = Executors.newFixedThreadPool(3);
    private final Map<ImageView, String> pendingPosters = new LinkedHashMap<>();
    private final LruCache<String, Bitmap> covers = new LruCache<>(12 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap image) {
            return image.getAllocationByteCount();
        }
    };

    AppUi ui;
    private SessionStore session;
    ScrollView scroll;
    LinearLayout content;
    private ImageView accountPicture;
    private Screen screen = Screen.CATALOG;
    String token;
    private boolean exchangePending;
    private int generation;
    private int savingGeneration = -1;
    private JSONObject openGame;
    private JSONObject openChronology;
    private int chronologyOwner;
    private String query = "";
    private boolean subtitles;
    private boolean dubbed;
    private int resumeStatus = 4;
    private int resumePlatform;
    private boolean resumeChronologies;
    private String resumeQuery = "";
    private boolean resumeSubtitles;
    private boolean resumeDubbed;
    private int collectionKind = -1;
    private String collectionQuery = "";
    private Bitmap heroImage;
    private String facebookUrl;
    private LinearLayout catalogListing;
    private ImageView backButton;
    private String role;
    private AdminScreens admin;
    private UpdateChecker updates;

    /** Página visitada: uma chave estável e a forma de desenhá-la de novo. */
    private static final class Page {
        final String key;
        final Runnable render;

        Page(String key, Runnable render) {
            this.key = key;
            this.render = render;
        }
    }

    private final ArrayDeque<Page> history = new ArrayDeque<>();
    private Page currentPage;
    private boolean restoring;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new AppUi(this);
        admin = new AdminScreens(this);
        updates = new UpdateChecker(this);
        session = new SessionStore(this);
        token = session.read("token");
        if (state != null) {
            screen = Screen.valueOf(state.getString("screen", Screen.CATALOG.name()));
            query = state.getString("query", "");
            subtitles = state.getBoolean("subtitles");
            dubbed = state.getBoolean("dubbed");
            resumeStatus = state.getInt("resume_status", 4);
            resumePlatform = state.getInt("resume_platform");
            resumeChronologies = state.getBoolean("resume_chronologies");
            resumeQuery = state.getString("resume_query", "");
            resumeSubtitles = state.getBoolean("resume_subtitles");
            resumeDubbed = state.getBoolean("resume_dubbed");
            collectionKind = state.getInt("collection_kind", -1);
            collectionQuery = state.getString("collection_query", "");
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
    protected void onResume() {
        super.onResume();
        updates.checkSoon();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("screen", screen.name());
        state.putString("query", query);
        state.putBoolean("subtitles", subtitles);
        state.putBoolean("dubbed", dubbed);
        state.putInt("resume_status", resumeStatus);
        state.putInt("resume_platform", resumePlatform);
        state.putBoolean("resume_chronologies", resumeChronologies);
        state.putString("resume_query", resumeQuery);
        state.putBoolean("resume_subtitles", resumeSubtitles);
        state.putBoolean("resume_dubbed", resumeDubbed);
        state.putInt("collection_kind", collectionKind);
        state.putString("collection_query", collectionQuery);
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
        header.setBackgroundColor(PANEL);
        header.setElevation(ui.dp(2));
        LinearLayout start = ui.row();
        backButton = ui.iconButton(R.drawable.ic_arrow_back, "Voltar", this::goBack);
        backButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams backPosition = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
        backPosition.setMarginEnd(ui.dp(6));
        start.addView(backButton, backPosition);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.marca);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription("Início");
        logo.setFocusable(true);
        logo.setOnClickListener(view -> show(Screen.CATALOG));
        start.addView(logo, new LinearLayout.LayoutParams(ui.dp(72), ui.dp(46)));
        FrameLayout.LayoutParams startPosition = new FrameLayout.LayoutParams(
            -2, -2, Gravity.START | Gravity.CENTER_VERTICAL);
        startPosition.setMarginStart(ui.dp(10));
        header.addView(start, startPosition);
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
        accountPicture.setOnClickListener(view -> openAccountMenu());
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

    void goBack() {
        if (!history.isEmpty()) {
            Page previous = history.pop();
            restoring = true;
            try {
                previous.render.run();
            } finally {
                restoring = false;
            }
        } else if (currentPage != null && !"screen:CATALOG".equals(currentPage.key)) {
            show(Screen.CATALOG);
        } else {
            finish();
        }
    }

    /**
     * Registra a página que está sendo aberta. Redesenhar a mesma página (filtros, nova tentativa)
     * não cria entrada no histórico; a Home zera o histórico.
     */
    void enter(String key, Runnable render) {
        Page page = new Page(key, render);
        if ("screen:CATALOG".equals(key)) {
            history.clear();
        } else if (!restoring && currentPage != null && !currentPage.key.equals(key)) {
            history.remove(currentPage);
            history.push(currentPage);
            while (history.size() > 40) history.removeLast();
        }
        currentPage = page;
        if (backButton != null) {
            backButton.setVisibility(history.isEmpty() && "screen:CATALOG".equals(key) ? View.GONE : View.VISIBLE);
        }
    }

    /** Desenha de novo a página atual, sem alterar o histórico. */
    void reload() {
        if (currentPage == null) {
            show(screen);
            return;
        }
        restoring = true;
        try {
            currentPage.render.run();
        } finally {
            restoring = false;
        }
    }

    void newContent() {
        generation++;
        pendingPosters.clear();
        catalogListing = null;
        scroll.removeAllViews();
        content = ui.column();
        ui.pad(content, 16, 14);
        content.addOnLayoutChangeListener((view, left, top, right, bottom,
            oldLeft, oldTop, oldRight, oldBottom) -> loadVisiblePosters());
        scroll.addView(content);
        scroll.requestFocus();
        scroll.scrollTo(0, 0);
    }

    void show(Screen target) {
        enter("screen:" + target.name(), () -> show(target));
        screen = target;
        openGame = null;
        openChronology = null;
        newContent();
        if (screen == Screen.CATALOG) {
            catalog();
            return;
        }
        if (token == null) {
            title(content, screen.label);
            showLogin(content);
            return;
        }
        switch (screen) {
            case RESUME -> resume();
            case BACKLOG -> backlog();
            case COLLECTION -> collection();
            case ACCOUNT -> account();
            case ADMIN -> admin.home();
            default -> { }
        }
    }

    private void openAccountMenu() {
        if (token == null) {
            show(Screen.ACCOUNT);
            return;
        }
        LinearLayout menu = ui.card();
        menu.setBackground(ui.rounded(PANEL, 8, LINE));
        ui.pad(menu, 6, 5);
        PopupWindow popup = new PopupWindow(menu, ui.dp(224), -2, true);
        popup.setBackgroundDrawable(ui.rounded(PANEL, 8, LINE));
        popup.setOutsideTouchable(true);
        popup.setElevation(ui.dp(10));
        for (Screen destination : Screen.values()) {
            if (destination == Screen.ADMIN && !isStaff()) continue;
            ui.add(menu, ui.menuAction(pageLabel(destination), () -> {
                popup.dismiss();
                show(destination);
            }), 0);
        }
        ui.add(menu, ui.menuAction("Sair", () -> {
            popup.dismiss();
            signOut();
        }), 0);
        popup.showAsDropDown(accountPicture, 0, ui.dp(6), Gravity.END);
    }

    boolean isStaff() {
        return "admin".equals(role) || "moderador".equals(role);
    }

    /** A página atual é substituída pela próxima, sem voltar para ela. */
    void replaceCurrentPage() {
        currentPage = null;
    }

    private String pageLabel(Screen destination) {
        return switch (destination) {
            case CATALOG -> "Home";
            case RESUME -> "Meu Currículo";
            case BACKLOG -> "Meu Backlog";
            case COLLECTION -> "Minha Coleção";
            case ACCOUNT -> "Meu Perfil";
            case ADMIN -> "Painel Admin";
        };
    }

    private void catalog() {
        ui.pad(content, 0, 0);
        ui.add(content, hero(), 0);
        catalogListing = ui.column();
        catalogListing.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(20));
        ui.add(content, catalogListing, 0);
        ui.add(catalogListing, gameFilters(query, subtitles, dubbed, (text, sub, dub) -> {
            query = text;
            subtitles = sub;
            dubbed = dub;
            show(Screen.CATALOG);
            scrollToCatalog();
        }), 0);
        loadPage(catalogListing, page -> api.catalogPath(query, subtitles, dubbed, page), null, null,
            this::posterCard, "Nenhum jogo encontrado.", 1);
    }

    @FunctionalInterface
    private interface GameFilterAction {
        void apply(String text, boolean subtitled, boolean dubbed);
    }

    private LinearLayout gameFilters(String initial, boolean sub, boolean dub, GameFilterAction submit) {
        LinearLayout filters = ui.card();
        ui.add(filters, ui.text("Buscar", 15, INK, true), 0);
        EditText search = ui.input("Nome, estúdio, plataforma ou marcador", initial, true);
        search.setContentDescription("Buscar jogos");
        search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        CheckBox subtitled = ui.filter("Legendado", sub);
        CheckBox dubbedControl = ui.filter("Dublado", dub);
        Runnable apply = () -> {
            InputMethodManager keyboard = getSystemService(InputMethodManager.class);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
            submit.apply(search.getText().toString().trim(), subtitled.isChecked(), dubbedControl.isChecked());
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
        ui.inline(filters, ui.action("Aplicar filtros", true, apply), 10);
        return filters;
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
        if (facebookUrl != null) {
            addFacebookLink(actions, facebookUrl);
        } else {
            runScreen(api::siteSettings, settings -> {
                facebookUrl = value(settings.optJSONObject("socials"), "facebook");
                addFacebookLink(actions, facebookUrl);
            }, failure -> {
                // Sem as configurações do site, o atalho para o currículo continua disponível.
            });
        }
        ui.add(copy, actions, 24);
        frame.addView(copy, new FrameLayout.LayoutParams(-1, -2));
        return frame;
    }

    private void addFacebookLink(LinearLayout actions, String link) {
        Uri uri = Uri.parse(link);
        if ("https".equals(uri.getScheme()) && uri.getHost() != null) {
            ui.fillRow(actions, ui.heroAction("Siga no Facebook", () -> openExternal(uri)), 12);
        }
    }

    private Bitmap readBrandImage(String name) {
        try (InputStream input = getAssets().open(name)) {
            return BitmapFactory.decodeStream(input);
        } catch (java.io.IOException unavailable) {
            return null;
        }
    }

    private void resume() {
        LinearLayout target = content;
        View waiting = progress(target);
        runScreen(() -> api.get(resumePath(1), token), data -> {
            target.removeView(waiting);
            JSONObject subject = data.optJSONObject("subject");
            JSONObject current = data.optJSONObject("nowPlaying");
            if (current != null) ui.add(target, featuredGame(current, "Jogando atualmente", 160, true), 10);
            ui.add(target, profileHeading(subject, "Meu Currículo",
                "Resumo do seu progresso por status e por plataforma."), 20);
            LinearLayout actions = ui.row();
            ui.fillRow(actions, ui.action("Ver Backlog", false, () -> show(Screen.BACKLOG)), 0);
            int userId = subject == null ? 0 : subject.optInt("id");
            if (userId > 0) {
                ui.fillRow(actions, ui.action("Compartilhar", true,
                    () -> share("Meu Currículo", curriculumShareUrl(userId))), 8);
            }
            ui.add(target, actions, 12);

            JSONArray chronologies = data.optJSONArray("chronologies");
            ui.add(target, ui.option("Jogos", "", !resumeChronologies, () -> changeResumeView(false)), 24);
            ui.add(target, ui.option("Cronologias", Integer.toString(chronologies == null ? 0 : chronologies.length()),
                resumeChronologies, () -> changeResumeView(true)), 4);
            if (resumeChronologies) {
                chronologyCards(target, chronologies, userId);
                return;
            }
            resumeGameFilters(target, data);
            renderPage(target, this::resumePath, token, "games", this::posterCard,
                "Nenhum jogo encontrado para o filtro selecionado.", 1, data.optJSONObject("games"));
        }, failure -> {
            target.removeView(waiting);
            error(target, failure, () -> show(Screen.RESUME));
        });
    }

    private void changeResumeView(boolean chronologies) {
        if (resumeChronologies == chronologies) return;
        resumeChronologies = chronologies;
        show(Screen.RESUME);
    }

    private String resumePath(int page) {
        return "/conta/curriculo?" + resumeParameters()
            .appendQueryParameter("page", Integer.toString(page)).build().getEncodedQuery();
    }

    private Uri.Builder resumeParameters() {
        Uri.Builder query = new Uri.Builder();
        if (resumeChronologies) return query.appendQueryParameter("view", "chronologies");
        query.appendQueryParameter("mode", resumePlatform > 0 ? "platform" : "all")
            .appendQueryParameter("status", STATUS[resumeStatus]);
        if (resumePlatform > 0) query.appendQueryParameter("platform", Integer.toString(resumePlatform));
        if (!resumeQuery.isEmpty()) query.appendQueryParameter("q", resumeQuery);
        if (resumeSubtitles) query.appendQueryParameter("sub", "1");
        if (resumeDubbed) query.appendQueryParameter("dub", "1");
        return query;
    }

    private String curriculumShareUrl(int userId) {
        return SITE + "/curriculo/" + userId + "?" + resumeParameters().build().getEncodedQuery();
    }

    private void resumeGameFilters(LinearLayout target, JSONObject data) {
        JSONObject summary = data.optJSONObject("summary");
        JSONObject selected = data.optJSONObject("selected");
        if (selected != null) resumePlatform = selected.optInt("platformId");
        for (int i = STATUS.length - 1; i >= 1; i--) {
            int pick = i;
            int count = summary == null ? 0 : summary.optInt(STATUS[i]);
            ui.add(target, ui.option(RESUME_LABELS[i], Integer.toString(count), resumeStatus == i, () -> {
                resumeStatus = pick;
                resumePlatform = 0;
                show(Screen.RESUME);
            }), i == STATUS.length - 1 ? 16 : 4);
        }
        String status = STATUS[resumeStatus];
        List<JSONObject> platforms = objects(data.optJSONArray("byPlatform"));
        platforms.removeIf(item -> item.optJSONObject("platform") == null || platformCount(item, status) == 0);
        Collator names = Collator.getInstance(PT_BR);
        names.setStrength(Collator.PRIMARY);
        platforms.sort(Comparator.<JSONObject>comparingInt(item -> platformCount(item, status)).reversed()
            .thenComparing(Comparator.<JSONObject>comparingInt(item ->
                item.optJSONObject("platform").optInt("release_year")).reversed())
            .thenComparing(item -> value(item.optJSONObject("platform"), "name"), names));
        if (!platforms.isEmpty()) {
            ui.add(target, ui.text("Plataformas com " + RESUME_LABELS[resumeStatus], 15, INK, true), 16);
        }
        for (JSONObject entry : platforms) {
            JSONObject platform = entry.optJSONObject("platform");
            int id = platform.optInt("id");
            ui.add(target, ui.option(value(platform, "name"), Integer.toString(platformCount(entry, status)),
                id == resumePlatform, () -> {
                    resumePlatform = id;
                    show(Screen.RESUME);
                }), 4);
        }
        ui.add(target, gameFilters(resumeQuery, resumeSubtitles, resumeDubbed, (text, sub, dub) -> {
            resumeQuery = text;
            resumeSubtitles = sub;
            resumeDubbed = dub;
            show(Screen.RESUME);
        }), 22);
    }

    private int platformCount(JSONObject item, String status) {
        JSONObject counts = item.optJSONObject("counts");
        return counts == null ? 0 : counts.optInt(status);
    }

    private void share(String title, String url) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_SUBJECT, title);
        startActivity(Intent.createChooser(send, title));
    }

    private void chronologyCards(LinearLayout target, JSONArray data, int userId) {
        ui.add(target, ui.text("Cronologias", 18, INK, true), 24);
        ui.add(target, ui.text("Ordenadas pela maior porcentagem de conclusão.", 14, MUTED, false), 4);
        List<JSONObject> items = objects(data);
        if (items.isEmpty()) {
            LinearLayout empty = ui.card();
            ui.add(empty, ui.text("Nenhuma cronologia iniciada.", 14, MUTED, false), 0);
            ui.add(target, empty, 12);
            return;
        }
        for (JSONObject item : items) {
            LinearLayout row = ui.row();
            row.setBackground(ui.touchable(PANEL, 8, LINE));
            row.setClipToOutline(true);
            JSONArray covers = item.optJSONArray("cover_urls");
            LinearLayout mosaic = ui.column();
            for (int y = 0; y < 2; y++) {
                LinearLayout line = ui.row();
                for (int x = 0; x < 2; x++) {
                    String url = covers == null ? "" : covers.optString(y * 2 + x, "");
                    ImageView image = coverView(url);
                    image.setBackgroundColor(SOFT);
                    line.addView(image, new LinearLayout.LayoutParams(0, -1, 1));
                }
                mosaic.addView(line, new LinearLayout.LayoutParams(-1, 0, 1));
            }
            row.addView(mosaic, new LinearLayout.LayoutParams(ui.dp(104), -1));
            LinearLayout body = ui.column();
            ui.pad(body, 12, 12);
            ui.add(body, ui.text(value(item, "name"), 16, INK, true), 0);
            ui.add(body, ui.text(value(item, "description"), 14, MUTED, false), 5);
            completion(body, item);
            ui.fillRow(row, body, 0);
            row.setFocusable(true);
            row.setOnClickListener(view -> chronology(userId, item));
            ui.add(target, row, 12);
        }
    }

    private void completion(LinearLayout target, JSONObject data) {
        int percent = Math.max(0, Math.min(100, data.optInt("completion_percent")));
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgress(percent);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(NAVY));
        progress.setContentDescription(percent + "% concluído");
        ui.add(target, progress, 8);
        ui.add(target, ui.text(percent + "% concluído · " + data.optInt("completed_steps") + " de "
            + data.optInt("total_steps") + " partes", 13, MUTED, true), 6);
    }

    private void chronology(int userId, JSONObject item) {
        enter("chronology:" + userId + ":" + item.optInt("id"), () -> chronology(userId, item));
        openGame = null;
        openChronology = item;
        chronologyOwner = userId;
        newContent();
        LinearLayout target = content;
        View waiting = progress(target);
        int id = item.optInt("id");
        runScreen(() -> api.chronology(userId, id), data -> {
            target.removeView(waiting);
            String name = value(item, "name");
            ui.add(target, profileHeading(data.optJSONObject("subject"), name, "Cronologia de você"), 12);
            LinearLayout actions = ui.row();
            ui.fillRow(actions, ui.action("Compartilhar", true, () ->
                share(name, SITE + "/curriculo/" + userId + "/cronologias/" + id)), 0);
            ui.fillRow(actions, ui.action("Voltar", false, this::goBack), 8);
            ui.add(target, actions, 12);
            LinearLayout summary = ui.card();
            String description = value(item, "description");
            if (!description.isEmpty()) ui.add(summary, ui.text(description, 14, MUTED, false), 0);
            JSONObject result = data.optJSONObject("progress");
            if (result != null) completion(summary, result);
            ui.add(target, summary, 16);
            for (JSONObject step : objects(data.optJSONArray("steps"))) {
                LinearLayout card = ui.card();
                String stepTitle = value(step, "title");
                if (stepTitle.isEmpty()) stepTitle = "Parte " + step.optInt("position");
                ui.add(card, ui.text(stepTitle, 16, INK, true), 0);
                boolean complete = step.optBoolean("is_completed");
                ui.inline(card, ui.chip(complete ? "Parte concluída" : "Pendente",
                    complete ? 0xff166534 : MUTED, complete ? 0xffdcfce7 : SOFT, 20), 6);
                for (JSONObject game : objects(step.optJSONArray("games"))) {
                    LinearLayout row = imageRow(value(game, "name"), value(game, "cover_url"));
                    LinearLayout info = (LinearLayout) row.getChildAt(1);
                    ui.add(info, ui.text(value(game, "status_label"), 13, MUTED, false), 5);
                    row.setBackground(ui.touchable(SOFT, 8, LINE));
                    row.setFocusable(true);
                    row.setOnClickListener(view -> detail(game));
                    ui.add(card, row, 8);
                }
                ui.add(target, card, 12);
            }
        }, failure -> {
            target.removeView(waiting);
            error(target, failure, () -> chronology(userId, item));
        });
    }

    private void backlog() {
        LinearLayout target = content;
        ui.pad(target, 0, 0);
        View waiting = progress(target);
        runScreen(() -> api.get("/conta/backlog", token), data -> {
            target.removeView(waiting);
            JSONArray entries = data.optJSONArray("items");
            int count = entries == null ? 0 : entries.length();
            LinearLayout heading = ui.column();
            ui.pad(heading, 16, 16);
            ui.add(heading, profileHeading(data.optJSONObject("subject"), "Meu Backlog",
                count + (count == 1 ? " jogo priorizado" : " jogos priorizados")), 0);
            ui.add(target, heading, 0);
            if (entries == null || entries.length() == 0) {
                LinearLayout empty = ui.card();
                ui.add(empty, ui.text("Nenhum jogo no backlog", 18, INK, true), 0);
                ui.add(empty, ui.text("Adicione jogos pela tela de informações de cada jogo.", 14, MUTED, false), 6);
                ui.inline(empty, ui.action("Ver jogos", true, () -> show(Screen.CATALOG)), 10);
                ui.add(heading, empty, 12);
                return;
            }
            boolean hasBanner = false;
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.optJSONObject(i);
                if (entry == null || entry.optJSONObject("game") == null) continue;
                JSONObject game = entry.optJSONObject("game");
                LinearLayout row = ui.column();
                ui.pad(row, 16, 4);
                if (!hasBanner) {
                    ui.add(target, featuredGame(game, "1º na fila", 214, false), 0);
                    hasBanner = true;
                } else {
                    gameRow(row, game);
                }
                if (entries.length() > 1) backlogOrder(row, entries, i);
                if (row.getChildCount() > 0) ui.add(target, row, 0);
            }
        }, error -> {
            target.removeView(waiting);
            error(target, error, () -> show(Screen.BACKLOG));
        });
    }

    private View profileHeading(JSONObject subject, String heading, String subtitle) {
        LinearLayout row = ui.row();
        ImageView photo = coverView(value(subject, "avatar_url"));
        photo.setBackground(ui.rounded(SOFT, 24, LINE));
        if (value(subject, "avatar_url").isEmpty()) photo.setImageResource(R.drawable.marca);
        row.addView(photo, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        LinearLayout labels = ui.column();
        ui.add(labels, ui.text(heading, 24, INK, true), 0);
        if (!subtitle.isEmpty()) ui.add(labels, ui.text(subtitle, 14, MUTED, false), 3);
        ui.fillRow(row, labels, 12);
        return row;
    }

    private View featuredGame(JSONObject game, String label, int height, boolean rounded) {
        LinearLayout captions = ui.column();
        ui.pad(captions, 16, 18);
        ui.inline(captions, ui.chip(label, INK, 0xf5ffffff, 20), 0);
        ui.add(captions, ui.text(value(game, "name"), 24, PANEL, true), 8);
        ui.inline(captions, ui.action("Ver jogo", false, () -> detail(game)), 10);
        return gameBanner(game, captions, height, rounded ? 8 : 0);
    }

    private FrameLayout gameBanner(JSONObject game, LinearLayout captions, int height, int radius) {
        FrameLayout banner = new FrameLayout(this);
        banner.setMinimumHeight(ui.dp(height));
        banner.setBackground(ui.rounded(NAVY, radius, 0));
        banner.setClipToOutline(radius > 0);
        ImageView image = coverView(value(game, "cover_url"));
        image.setBackgroundColor(NAVY);
        image.setClipToOutline(false);
        banner.addView(image, new FrameLayout.LayoutParams(-1, -1));
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{0xe6000000, 0x66000000, 0x00000000}));
        banner.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        banner.addView(captions, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        return banner;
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
        LinearLayout target = content;
        ui.add(target, ui.text("Minha Coleção" + (collectionKind < 0 ? "" : "  /  " + COLLECTION_LABELS[collectionKind]),
            13, MUTED, false), 6);
        title(target, collectionKind < 0 ? "Minha Coleção" : COLLECTION_LABELS[collectionKind]);
        FlowLayout categories = new FlowLayout(this, ui.dp(8));
        categories.addView(ui.action("Resumo", collectionKind < 0, () -> collectionCategory(-1)));
        for (int i = 0; i < COLLECTIONS.length; i++) {
            int selected = i;
            categories.addView(ui.action(COLLECTION_LABELS[i], collectionKind == i, () -> collectionCategory(selected)));
        }
        ui.add(target, categories, 16);
        if (collectionKind < 0) {
            collectionSummary(target);
            return;
        }
        LinearLayout filters = ui.card();
        ui.add(filters, ui.text("Pesquisar pelo nome", 14, INK, true), 0);
        EditText field = ui.input("Pesquisar coleção...", collectionQuery, true);
        field.setContentDescription("Pesquisar pelo nome");
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(150)});
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        Runnable apply = () -> {
            collectionQuery = field.getText().toString().trim();
            InputMethodManager keyboard = getSystemService(InputMethodManager.class);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(field.getWindowToken(), 0);
            show(Screen.COLLECTION);
        };
        field.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            apply.run();
            return true;
        });
        ui.add(filters, field, 4);
        ui.inline(filters, ui.action("Pesquisar", true, apply), 10);
        ui.add(target, filters, 18);
        int kind = collectionKind;
        String term = collectionQuery;
        IntFunction<String> path = page -> collectionPath(kind, term, page);
        View waiting = progress(target);
        runScreen(() -> api.get(path.apply(1), token), data -> {
            target.removeView(waiting);
            JSONObject paginator = data.optJSONObject("items");
            if (paginator != null) {
                ui.add(target, ui.text(paginator.optInt("total") + " registro(s) encontrado(s)", 14, MUTED, false), 14);
            }
            renderPage(target, path, token, "items", this::collectionRow,
                "Nenhum item encontrado.", 1, paginator);
        }, failure -> {
            target.removeView(waiting);
            error(target, failure, () -> show(Screen.COLLECTION));
        });
    }

    private void collectionCategory(int category) {
        if (collectionKind != category) collectionQuery = "";
        collectionKind = category;
        show(Screen.COLLECTION);
    }

    private String collectionPath(int kind, String term, int page) {
        Uri.Builder path = Uri.parse("/conta/colecao/" + COLLECTIONS[kind]).buildUpon()
            .appendQueryParameter("page", Integer.toString(page));
        if (!term.isEmpty()) path.appendQueryParameter("q", term);
        return path.toString();
    }

    private void collectionSummary(LinearLayout target) {
        View waiting = progress(target);
        String credential = token;
        runScreen(() -> {
            JSONObject sections = new JSONObject();
            for (int i = 0; i < COLLECTIONS.length; i++) {
                sections.put(COLLECTIONS[i], api.get(collectionPath(i, "", 1), credential).getJSONObject("items"));
            }
            return sections;
        }, sections -> {
            target.removeView(waiting);
            int total = 0;
            for (String kind : COLLECTIONS) total += sections.optJSONObject(kind).optInt("total");
            LinearLayout banner = ui.column();
            banner.setBackground(ui.rounded(NAVY, 16, 0));
            ui.pad(banner, 22, 22);
            ui.add(banner, ui.text("Inventário gamer", 14, 0xffd1d5db, false), 0);
            ui.add(banner, ui.text(total + (total == 1 ? " item" : " itens"), 34, PANEL, true), 4);
            for (int i = 0; i < COLLECTIONS.length; i++) {
                int category = i;
                String count = Integer.toString(sections.optJSONObject(COLLECTIONS[i]).optInt("total"));
                ui.add(banner, ui.option(COLLECTION_LABELS[i], count, true, () -> collectionCategory(category)), 6);
            }
            ui.add(target, banner, 18);
            for (int i = 0; i < COLLECTIONS.length; i++) {
                int category = i;
                ui.add(target, ui.option(COLLECTION_LABELS[i], "Ver todos", false,
                    () -> collectionCategory(category)), 18);
                List<JSONObject> items = objects(sections.optJSONObject(COLLECTIONS[i]).optJSONArray("data"));
                if (items.isEmpty()) {
                    ui.add(target, ui.text("Nenhum item nesta seção.", 14, MUTED, false), 6);
                }
                for (JSONObject item : items.subList(0, Math.min(items.size(), 2))) collectionRow(target, item);
            }
        }, failure -> {
            target.removeView(waiting);
            error(target, failure, () -> show(Screen.COLLECTION));
        });
    }

    private void account() {
        LinearLayout target = content;
        View waiting = progress(target);
        runScreen(() -> api.get("/conta", token), data -> {
            target.removeView(waiting);
            JSONObject user = data.optJSONObject("user");
            role = value(user, "role");
            loadArtwork(accountPicture, value(user, "avatar_url"));
            ui.add(target, profileHeading(user, "Meu Perfil", ""), 12);
            if (isStaff()) ui.add(target, admin.entryCard(), 16);
            profileField(target, "Nome", value(user, "name"), 20);
            profileField(target, "E-mail", value(user, "email"), 16);
            ui.add(target, ui.text("O e-mail é vinculado ao Google.", 12, MUTED, false), 5);
            ui.inline(target, ui.action("Sair", false, this::signOut), 18);
        }, failure -> {
            target.removeView(waiting);
            error(target, failure, () -> show(Screen.ACCOUNT));
        });
    }

    private void profileField(LinearLayout target, String label, String value, int margin) {
        ui.add(target, ui.text(label, 14, INK, true), margin);
        TextView field = ui.text(value, 15, INK, false);
        field.setBackground(ui.rounded(SOFT, 6, LINE));
        ui.pad(field, 12, 12);
        field.setTextIsSelectable(true);
        ui.add(target, field, 4);
    }

    private void signOut() {
        mutate("DELETE", "/conta/sessao", null, () -> {
            forgetToken();
            show(Screen.CATALOG);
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
                        if (openGame != null) {
                            refreshHeaderAvatar();
                            detail(openGame);
                        } else if (screen == Screen.RESUME || screen == Screen.BACKLOG || screen == Screen.COLLECTION) {
                            refreshHeaderAvatar();
                            show(screen);
                        } else {
                            show(Screen.ACCOUNT);
                        }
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
            renderPage(target, path, auth, container, render, empty, page, paginator);
        }, failure -> {
            target.removeView(waiting);
            error(target, failure, this::reload);
        });
    }

    private void renderPage(LinearLayout target, IntFunction<String> path, String auth, String container,
                            BiConsumer<LinearLayout, JSONObject> render, String empty, int page,
                            JSONObject paginator) {
        List<JSONObject> rows = objects(paginator == null ? null : paginator.optJSONArray("data"));
        if (rows.isEmpty()) {
            if (page == 1) {
                LinearLayout emptyState = ui.card();
                ui.add(emptyState, ui.text(empty, 14, MUTED, false), 0);
                ui.add(target, emptyState, 12);
            }
            return;
        }
        for (JSONObject row : rows) render.accept(target, row);
        if (page < paginator.optInt("last_page", 1)) {
            Button more = ui.action("Ver mais", false, () -> {
                target.removeView(target.getChildAt(target.getChildCount() - 1));
                loadPage(target, path, auth, container, render, empty, page + 1);
            });
            ui.add(target, more, 12);
        }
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
        String description = descriptionExcerpt(game);
        if (!description.isEmpty()) {
            TextView excerpt = ui.text(description, 14, 0xfff0f9ff, false);
            excerpt.setMaxLines(3);
            excerpt.setEllipsize(TextUtils.TruncateAt.END);
            ui.add(caption, excerpt, 4);
        }
        poster.addView(caption, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        LinearLayout ratings = ui.column();
        double score = game.optDouble("overall_score");
        double personal = game.optDouble("user_score");
        if (Double.isFinite(score)) ui.inline(ratings, scoreBadge("Nota Geral", score, 10, 2), 0);
        if (personal > 0) ui.inline(ratings, scoreBadge("Minha nota", personal, 10, 2), 6);
        if (ratings.getChildCount() > 0) {
            ratings.setGravity(Gravity.END);
            FrameLayout.LayoutParams badgePosition = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            badgePosition.topMargin = ui.dp(12);
            badgePosition.setMarginEnd(ui.dp(12));
            poster.addView(ratings, badgePosition);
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
        LinearLayout card = ui.column();
        card.setBackground(ui.rounded(PANEL, 16, LINE));
        card.setClipToOutline(true);
        FrameLayout artwork = new FrameLayout(this);
        artwork.setBackgroundColor(SOFT);
        ImageView image = coverView("");
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams picture = new FrameLayout.LayoutParams(-1, -1);
        picture.setMargins(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        artwork.addView(image, picture);
        String url = value(item, "image");
        if (!url.isEmpty()) pendingPosters.put(image, url);
        String kind = value(item, "kind");
        if ("acessorios".equals(kind)) {
            TextView quantity = ui.chip("×" + item.optInt("quantity", 1), PANEL, NAVY, 20);
            FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.TOP);
            badge.setMargins(0, ui.dp(12), ui.dp(12), 0);
            artwork.addView(quantity, badge);
        }
        int width = getResources().getConfiguration().screenWidthDp - 32;
        card.addView(artwork, withMargin(ui.dp(Math.max(160, Math.min(330, Math.round(width * .75f)))), 0));
        LinearLayout info = ui.column();
        ui.pad(info, 16, 14);
        String name = value(item, "title");
        ui.add(info, ui.text(name, 16, INK, true), 0);
        double price = item.optDouble("sale_price");
        String sale = Double.isFinite(price)
            ? "Valor para Venda: " + java.text.NumberFormat.getCurrencyInstance(PT_BR).format(price) : "Não está a venda";
        ui.add(info, ui.text(sale, 14, INK, true), 8);
        String platforms = joined(item.optJSONArray("platforms"), "name");
        if (!platforms.isEmpty()) ui.add(info, ui.text(platforms, 13, MUTED, false), 4);
        JSONArray badges = item.optJSONArray("badges");
        if (badges != null && badges.length() > 0) {
            List<String> labels = new ArrayList<>();
            for (int i = 0; i < badges.length(); i++) labels.add(badges.optString(i));
            ui.add(info, chips(labels, MUTED, SOFT), 8);
        }
        ui.add(card, info, 0);
        if (!url.isEmpty()) {
            artwork.setContentDescription("Ampliar imagem de " + name);
            artwork.setFocusable(true);
            artwork.setOnClickListener(view -> inspectGallery(name, java.util.Collections.singletonList(url), 0));
        }
        ui.add(parent, card, 14);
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

    void detail(JSONObject game) {
        enter("game:" + game.optInt("id"), () -> detail(game));
        openGame = game;
        newContent();
        LinearLayout target = content;
        ui.pad(target, 0, 0);
        LinearLayout breadcrumb = ui.row();
        ui.pad(breadcrumb, 16, 3);
        breadcrumb.addView(ui.menuAction("Início", () -> show(Screen.CATALOG)));
        TextView current = ui.text("/  " + value(game, "name"), 14, MUTED, false);
        current.setSingleLine(true);
        current.setEllipsize(TextUtils.TruncateAt.END);
        ui.fillRow(breadcrumb, current, 3);
        if (isStaff() && game.optInt("id") > 0) {
            Button edit = ui.soft("Editar", ACCENT, ACCENT_SOFT, () -> admin.gameForm(game.optInt("id")));
            edit.setTextSize(13);
            edit.setMinHeight(ui.dp(38));
            edit.setMinimumHeight(ui.dp(38));
            breadcrumb.addView(edit);
        }
        ui.add(target, breadcrumb, 0);
        String credential = token;
        if (credential == null) {
            gameDetails(target, game, new JSONObject(), false);
            return;
        }
        View waiting = progress(target);
        runScreen(() -> api.get(gamePath(game), credential), data -> {
            target.removeView(waiting);
            JSONObject details = data.optJSONObject("game");
            gameDetails(target, details == null ? game : details, data, true);
        }, failure -> {
            target.removeView(waiting);
            if (failure instanceof ApiClient.HttpError http && http.status == 401) {
                error(target, failure, () -> detail(game));
                return;
            }
            gameDetails(target, game, new JSONObject(), false);
            LinearLayout retry = ui.column();
            ui.pad(retry, 16, 10);
            ui.add(target, retry, 0);
            error(retry, failure, () -> detail(game));
        });
    }

    private void gameDetails(LinearLayout target, JSONObject game, JSONObject data, boolean authenticated) {
        LinearLayout captions = ui.column();
        ui.pad(captions, 16, 22);
        ui.add(captions, ui.text(value(game, "name"), 26, PANEL, true), 0);
        List<String> metadata = new ArrayList<>();
        String studio = value(game.optJSONObject("studio"), "name");
        if (!studio.isEmpty()) metadata.add("Estúdio: " + studio);
        String age = value(game, "age_rating");
        if (!age.isEmpty()) metadata.add("Classificação: " + age);
        if (game.optBoolean("ptbr_subtitled")) metadata.add("Legendado PT-BR");
        if (game.optBoolean("ptbr_dubbed")) metadata.add("Dublado PT-BR");
        if (!metadata.isEmpty()) ui.add(captions, chips(metadata, PANEL, 0x35ffffff), 8);
        LinearLayout scores = ui.column();
        ui.add(captions, scores, 10);
        gameScores(scores, game);
        int viewport = getResources().getConfiguration().screenHeightDp;
        ui.add(target, gameBanner(game, captions, Math.max(320, Math.round(viewport * .46f)), 0), 0);

        LinearLayout body = ui.column();
        ui.pad(body, 16, 20);
        ui.add(target, body, 0);
        gameGallery(body, game);
        ui.add(body, ui.text("Descrição", 18, INK, true), 12);
        descriptionParagraphs(body, description(game));
        ui.add(body, ui.text("Marcadores", 15, INK, true), 22);
        List<String> tags = new ArrayList<>();
        for (JSONObject tag : objects(game.optJSONArray("tags"))) {
            String slug = value(tag, "slug");
            if (!slug.isEmpty()) tags.add("#" + slug);
        }
        ui.add(body, tags.isEmpty() ? ui.text("—", 14, MUTED, false) : chips(tags, INK, PANEL), 6);
        ui.add(body, ui.text("Comentários da Comunidade", 18, INK, true), 24);
        LinearLayout comments = ui.column();
        ui.add(body, comments, 0);
        loadComments(comments, game.optInt("id"), 1);

        List<JSONObject> platforms = objects(game.optJSONArray("platforms"));
        platforms.sort(Comparator.comparing((JSONObject p) -> p.isNull("release_date"))
            .thenComparing(p -> value(p, "release_date"))
            .thenComparing(p -> value(p, "name"), Collator.getInstance(PT_BR)));
        LinearLayout releases = ui.card();
        dataRow(releases, "Plataformas", "Release", true, 0);
        if (platforms.isEmpty()) ui.add(releases, ui.text("—", 14, MUTED, false), 6);
        for (JSONObject platform : platforms) {
            dataRow(releases, value(platform, "name"), displayDate(value(platform, "release_date")), false, 8);
        }
        ui.add(body, releases, 22);
        LinearLayout stats = ui.card();
        ui.add(body, stats, 12);
        gameStats(stats, game);
        gameLinks(body, game);
        LinearLayout form = ui.card();
        ui.add(form, ui.text("Minhas Informações", 15, INK, true), 0);
        ui.add(body, form, 12);
        if (authenticated) gameActions(form, game, data, platforms, scores, stats);
        else if (token == null) {
            LinearLayout feedback = ui.column();
            ui.inline(form, ui.action("Entre para salvar suas informações", false, () -> startLogin(feedback)), 8);
            ui.add(form, feedback, 0);
        }
    }

    private void gameLinks(LinearLayout target, JSONObject game) {
        LinearLayout links = ui.card();
        ui.add(links, ui.text("Links", 15, INK, true), 0);
        for (JSONObject link : objects(game.optJSONArray("external_links"))) {
            Uri uri = Uri.parse(value(link, "url"));
            String label = value(link, "label");
            if ("https".equals(uri.getScheme()) && uri.getHost() != null && !label.isEmpty()) {
                Button action = ui.menuAction(label, () -> openExternal(uri));
                action.setTextColor(ACCENT);
                ui.add(links, action, 2);
            }
        }
        if (links.getChildCount() > 1) ui.add(target, links, 12);
    }

    private View chips(List<String> labels, int foreground, int background) {
        FlowLayout flow = new FlowLayout(this, ui.dp(6));
        for (String label : labels) flow.addView(ui.chip(label, foreground, background, 5));
        return flow;
    }

    private void dataRow(LinearLayout parent, String label, String value, boolean bold, int margin) {
        LinearLayout row = ui.row();
        ui.fillRow(row, ui.text(label, 14, INK, bold), 0);
        if (!value.isEmpty()) row.addView(ui.text(value, 13, bold ? INK : MUTED, bold));
        ui.add(parent, row, margin);
    }

    private String displayDate(String value) {
        try {
            return java.time.LocalDate.parse(value).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        } catch (java.time.format.DateTimeParseException invalid) {
            return value;
        }
    }

    /**
     * Texto da descrição com quebras de linha preservadas, como o site faz com whitespace-pre-line.
     * Só converte HTML quando a descrição realmente contém marcação.
     */
    private String description(JSONObject game) {
        String raw = value(game, "description").replace("\r\n", "\n").replace('\r', '\n');
        if (raw.matches("(?s).*<\\s*(p|br|div|ul|ol|li|h[1-6]|strong|em|b|i)\\b[^>]*>.*")) {
            raw = Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString();
        }
        StringBuilder text = new StringBuilder();
        for (String line : raw.split("\n", -1)) text.append(line.trim()).append('\n');
        return text.toString().replaceAll("\n{3,}", "\n\n").trim();
    }

    /** Uma linha para cartões e resumos. */
    private String descriptionExcerpt(JSONObject game) {
        return description(game).replaceAll("\\s+", " ");
    }

    private void descriptionParagraphs(LinearLayout target, String description) {
        if (description.isEmpty()) {
            ui.add(target, ui.text("Sem descrição.", 16, MUTED, false), 8);
            return;
        }
        boolean first = true;
        for (String paragraph : description.split("\n\n")) {
            if (paragraph.isBlank()) continue;
            TextView view = ui.text(paragraph, 16, 0xff334155, false);
            view.setLineSpacing(ui.dp(3), 1.1f);
            view.setTextIsSelectable(true);
            view.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NORMAL);
            ui.add(target, view, first ? 8 : 14);
            first = false;
        }
    }

    private void gameScores(LinearLayout target, JSONObject game) {
        target.removeAllViews();
        FlowLayout badges = new FlowLayout(this, ui.dp(8));
        double community = game.optDouble("overall_score");
        double metascore = game.optDouble("metacritic_metascore");
        double user = game.optDouble("metacritic_user_score");
        if (Double.isFinite(community)) badges.addView(scoreBadge("Nota desta comunidade", community, 10, 2));
        if (metascore > 0) badges.addView(scoreBadge("Metascore", metascore, 100, 0));
        if (user > 0) badges.addView(scoreBadge("User Score", user, 10, 2));
        target.setVisibility(badges.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        ui.add(target, badges, 0);
    }

    private View scoreBadge(String label, double score, int scale, int decimals) {
        LinearLayout badge = ui.row();
        badge.setBackground(ui.rounded(0xf2ffffff, 8, LINE));
        ui.pad(badge, 7, 5);
        badge.addView(ui.text(label, 11, INK, true));
        double fraction = score / scale;
        int color = fraction >= .75 ? 0xff166534 : fraction >= .50 ? 0xff92400e : 0xff991b1b;
        String points = String.format(PT_BR, "%." + decimals + "f", score);
        TextView number = ui.chip(points, PANEL, color, 5);
        LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(-2, -2);
        position.setMarginStart(ui.dp(6));
        badge.addView(number, position);
        badge.setContentDescription(label + ": " + points + " de " + scale);
        return badge;
    }

    private void gameStats(LinearLayout stats, JSONObject game) {
        stats.removeAllViews();
        ui.add(stats, ui.text("Detalhes", 15, INK, true), 0);
        double difficulty = game.optDouble("difficulty");
        double finish = game.optDouble("hours_to_finish");
        double average = game.optDouble("gameplay_hours");
        if (Double.isFinite(difficulty)) dataRow(stats, "Dificuldade", String.format(PT_BR, "%.2f / 10", difficulty), false, 8);
        if (finish > 0) dataRow(stats, "Horas para Finalizar", String.format(PT_BR, "%.0f h", finish), false, 8);
        if (Double.isFinite(average)) dataRow(stats, "Média de horas jogadas", String.format(PT_BR, "%.1f h", average), false, 8);
        stats.setVisibility(stats.getChildCount() > 1 ? View.VISIBLE : View.GONE);
    }

    private void gameGallery(LinearLayout body, JSONObject game) {
        JSONArray source = game.optJSONArray("gallery_urls");
        if (source == null) return;
        List<String> urls = new ArrayList<>();
        for (int i = 0; i < source.length(); i++) {
            if (!source.isNull(i) && !source.optString(i).isEmpty()) urls.add(source.optString(i));
        }
        if (urls.isEmpty()) return;
        HorizontalScrollView strip = new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout thumbnails = ui.row();
        strip.addView(thumbnails);
        for (int i = 0; i < urls.size(); i++) {
            int index = i;
            ImageView thumbnail = coverView(urls.get(index));
            thumbnail.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            thumbnail.setContentDescription("Imagem " + (i + 1) + " de " + value(game, "name"));
            thumbnail.setFocusable(true);
            thumbnail.setOnClickListener(view -> inspectGallery(value(game, "name"), urls, index));
            LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(ui.dp(96), ui.dp(96));
            position.setMarginEnd(ui.dp(8));
            thumbnails.addView(thumbnail, position);
        }
        ui.add(body, strip, 0);
    }

    private void inspectGallery(String title, List<String> urls, int initial) {
        ImageView photo = coverView(urls.get(initial));
        photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        photo.setAdjustViewBounds(true);
        photo.setMinimumHeight(ui.dp(180));
        photo.setMaxHeight(ui.dp(Math.max(180, getResources().getConfiguration().screenHeightDp / 2)));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title + " · " + (initial + 1) + "/" + urls.size())
            .setView(photo).setNeutralButton("Fechar", null).create();
        if (urls.size() > 1) {
            dialog.setButton(AlertDialog.BUTTON_NEGATIVE, "Anterior", (window, which) -> {});
            dialog.setButton(AlertDialog.BUTTON_POSITIVE, "Próxima", (window, which) -> {});
        }
        dialog.show();
        if (urls.size() == 1) return;
        int[] index = {initial};
        for (int direction : new int[]{-1, 1}) {
            int button = direction < 0 ? AlertDialog.BUTTON_NEGATIVE : AlertDialog.BUTTON_POSITIVE;
            dialog.getButton(button).setOnClickListener(view -> {
                index[0] = (index[0] + direction + urls.size()) % urls.size();
                photo.setImageDrawable(null);
                loadArtwork(photo, urls.get(index[0]));
                dialog.setTitle(title + " · " + (index[0] + 1) + "/" + urls.size());
            });
        }
    }

    private void loadComments(LinearLayout target, int gameId, int page) {
        if (gameId <= 0) return;
        View waiting = progress(target);
        runScreen(() -> api.comments(gameId, page), data -> {
            target.removeView(waiting);
            List<JSONObject> comments = objects(data.optJSONArray("data"));
            if (comments.isEmpty() && page == 1) {
                ui.add(target, ui.text("Ainda não há comentários.", 14, MUTED, false), 6);
            }
            for (JSONObject comment : comments) {
                JSONObject author = comment.optJSONObject("author");
                LinearLayout card = ui.card();
                String note = value(author, "score");
                dataRow(card, value(author, "name"), note.isEmpty() ? "" : note + " / 10", true, 0);
                if (author != null) {
                    String platform = value(author.optJSONObject("platform"), "name");
                    if (!platform.isEmpty()) ui.add(card, ui.text(platform, 12, MUTED, false), 4);
                }
                ui.add(card, ui.text(value(comment, "content"), 14, INK, false), 6);
                ui.add(target, card, 8);
            }
            JSONObject pages = data.optJSONObject("pagination");
            if (pages != null && page < pages.optInt("last_page")) {
                Button more = ui.action("Ver mais comentários", false, () -> {
                    target.removeView(target.getChildAt(target.getChildCount() - 1));
                    loadComments(target, gameId, page + 1);
                });
                ui.add(target, more, 10);
            }
        }, failure -> {
            target.removeView(waiting);
            message(target, "Não foi possível carregar os comentários.", () -> loadComments(target, gameId, page));
        });
    }

    private void gameActions(LinearLayout form, JSONObject game, JSONObject data, List<JSONObject> platforms,
                             LinearLayout scores, LinearLayout stats) {
        String path = gamePath(game);
        Button backlog = ui.action("", false, () -> {});
        updateBacklogButton(backlog, data.optBoolean("isBacklogged"));
        backlog.setOnClickListener(view -> {
            boolean previous = Boolean.TRUE.equals(backlog.getTag());
            save(form, previous ? "DELETE" : "POST", path + "/backlog", null,
                result -> updateBacklogButton(backlog, result.optBoolean("is_backlogged", !previous)));
        });
        JSONObject statuses = data.optJSONObject("myPlatformStatuses");
        for (JSONObject platform : platforms) progressChoice(form, game, platform, statuses, backlog);

        JSONObject info = data.optJSONObject("myInfo");
        SeekBar score = scoreField(form, "Minha nota (1 a 10)", info == null ? 0 : info.optInt("score"));
        SeekBar difficulty = scoreField(form, "Dificuldade (1 a 10)", info == null ? 0 : info.optInt("difficulty"));
        EditText hours = number(form, "Horas de Jogo", value(info, "gameplay_hours"));
        ui.add(form, ui.text("Minhas considerações", 14, INK, true), 12);
        EditText notes = ui.input("Compartilhe suas impressões sobre o jogo...", value(info, "notes"), false);
        notes.setMinLines(4);
        notes.setGravity(Gravity.TOP | Gravity.START);
        notes.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10000)});
        ui.add(form, notes, 4);
        ui.add(form, ui.text("O backlog permite organizar todos os jogos que você pretende priorizar.", 12, MUTED, false), 10);
        FlowLayout actions = new FlowLayout(this, ui.dp(8));
        actions.addView(ui.action("Salvar", true, () -> {
            try {
                JSONObject payload = json("score", score.getProgress(), "difficulty", difficulty.getProgress(),
                    "gameplay_hours", numberValue(hours, Integer.MAX_VALUE), "notes", notes.getText().toString().trim());
                save(form, "POST", path + "/minhas-informacoes", payload, response -> {
                    try {
                        game.put("overall_score", response.opt("overall_score"));
                        game.put("difficulty", response.opt("avg_difficulty"));
                        game.put("gameplay_hours", response.opt("avg_gameplay_hours"));
                    } catch (JSONException invalid) {
                        toast("Informações salvas.");
                        return;
                    }
                    gameScores(scores, game);
                    gameStats(stats, game);
                    toast("Informações salvas.");
                });
            } catch (NumberFormatException invalid) {
                hours.setError("Confira as horas jogadas.");
            }
        }));
        actions.addView(backlog);
        ui.add(form, actions, 12);
    }

    private void updateBacklogButton(Button button, boolean backlogged) {
        button.setTag(backlogged);
        button.setText(backlogged ? "Remover do Backlog" : "Adicionar ao Backlog");
        button.setTextColor(backlogged ? 0xff991b1b : INK);
        button.setBackground(ui.touchable(backlogged ? 0xfffef2f2 : PANEL, 8, backlogged ? 0xfffecaca : LINE));
    }

    private void progressChoice(LinearLayout target, JSONObject game, JSONObject platform, JSONObject statuses,
                                Button backlog) {
        int platformId = platform.optInt("id");
        String previous = value(statuses, Integer.toString(platformId));
        int current = Math.max(0, Arrays.asList(STATUS).indexOf(previous));
        String platformName = value(platform, "name");
        Button status = ui.action(STATUS_LABELS[current] + " ▾", false, () -> {});
        status.setTag(current);
        status.setContentDescription("Meu status em " + platformName + ": " + STATUS_LABELS[current]);
        status.setOnClickListener(view -> {
            if (savingGeneration == generation) return;
            int selected = (int) status.getTag();
            new AlertDialog.Builder(this)
                .setTitle(platformName)
                .setSingleChoiceItems(STATUS_LABELS, selected, (dialog, option) -> {
                    dialog.dismiss();
                    if (option == selected) return;
                    save(target, "POST", gamePath(game) + "/plataformas/" + platformId + "/status",
                        json("status", STATUS[option]), response -> {
                            status.setText(STATUS_LABELS[option] + " ▾");
                            status.setTag(option);
                            status.setContentDescription("Meu status em " + platformName + ": " + STATUS_LABELS[option]);
                            updateBacklogButton(backlog,
                                response.optBoolean("is_backlogged", Boolean.TRUE.equals(backlog.getTag())));
                        });
                })
                .setNegativeButton("Cancelar", null)
                .show();
        });
        LinearLayout row = ui.row();
        ui.fillRow(row, ui.text(platformName, 14, INK, false), 0);
        ui.fillRow(row, status, 8);
        ui.add(target, row, 6);
    }

    private SeekBar scoreField(LinearLayout form, String label, int value) {
        ui.add(form, ui.text(label, 14, INK, true), 12);
        SeekBar slider = new SeekBar(this);
        slider.setMax(10);
        slider.setProgress(value);
        slider.setContentDescription(label);
        slider.setMinimumHeight(ui.dp(36));
        ui.add(form, slider, 2);
        TextView result = ui.text(slider.getProgress() + " / 10", 12, MUTED, false);
        ui.add(form, result, 0);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                result.setText(progress + " / 10");
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        return slider;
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

    ImageView coverView(String path) {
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
                String accountRole = value(user, "role");
                runOnUiThread(() -> {
                    if (isDestroyed() || !credential.equals(token)) return;
                    role = accountRole;
                    loadArtwork(accountPicture, avatar);
                });
            } catch (Exception unavailable) {
                // O botão de conta continua disponível com o ícone padrão.
            }
        });
    }

    void loadArtwork(ImageView image, String path) {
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

    LinearLayout.LayoutParams withMargin(int height, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, height);
        params.topMargin = ui.dp(margin);
        return params;
    }

    View progress(LinearLayout target) {
        ProgressBar indicator = new ProgressBar(this);
        indicator.setContentDescription("Carregando");
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34));
        params.gravity = Gravity.CENTER_HORIZONTAL;
        params.topMargin = ui.dp(20);
        target.addView(indicator, params);
        return indicator;
    }

    private void mutate(String method, String path, JSONObject data, Runnable done) {
        save(content, method, path, data, result -> done.run());
    }

    private void save(LinearLayout target, String method, String path, JSONObject data, Consumer<JSONObject> done) {
        if (savingGeneration == generation) return;
        savingGeneration = generation;
        String credential = token;
        View waiting = progress(target);
        runScreen(() -> api.request(method, path, credential, data), response -> {
            savingGeneration = -1;
            target.removeView(waiting);
            done.accept(response);
        }, failure -> {
            savingGeneration = -1;
            target.removeView(waiting);
            error(target, failure, () -> save(target, method, path, data, done));
        });
    }

    /** Tarefa em segundo plano que não depende da tela atual; falhas são ignoradas. */
    void background(Callable<JSONObject> work, Consumer<JSONObject> success) {
        requests.execute(() -> {
            try {
                JSONObject data = work.call();
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) success.accept(data);
                });
            } catch (Exception unavailable) {
                // Sem conexão, a próxima abertura do app tenta de novo.
            }
        });
    }

    void runScreen(Callable<JSONObject> work, Consumer<JSONObject> success, Consumer<Exception> failure) {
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

    void error(LinearLayout target, Exception failure, Runnable retry) {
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

    void openExternal(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException error) {
            toast("Não há um navegador disponível para abrir este link.");
        }
    }

    private void forgetToken() {
        resetHeaderAvatar();
        token = null;
        role = null;
        session.remove("token");
    }

    void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private static String gamePath(JSONObject game) {
        return "/conta/jogos/" + game.optInt("id");
    }

    static String value(JSONObject object, String name) {
        return object == null || object.isNull(name) ? "" : object.optString(name, "");
    }

    static List<JSONObject> objects(JSONArray array) {
        List<JSONObject> result = new ArrayList<>();
        if (array == null) return result;
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item != null) result.add(item);
        }
        return result;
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

    static JSONObject json(Object... fields) {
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
