package br.com.curriculogamer.app;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static br.com.curriculogamer.app.AppUi.*;

/** Painel administrativo nativo: jogos, solicitações e usuários. */
final class AdminScreens {
    private static final String BASE = "/conta/admin";
    private static final String[] STATUS = {"liberado", "avaliacao", "inativo"};
    private static final String[] STATUS_LABELS = {"Liberado", "Em avaliação", "Inativo"};
    private static final String[] SORTS = {"newest", "updated", "name_asc", "name_desc", "score_desc", "oldest"};
    private static final String[] SORT_LABELS = {"Últimos cadastrados", "Atualizados recentemente", "Nome: A–Z",
        "Nome: Z–A", "Nota geral: maior primeiro", "Primeiros cadastrados"};
    private static final String[] ROLES = {"co.mum", "moderador", "admin"};
    private static final String[] ROLE_LABELS = {"Comum", "Moderador", "Admin"};

    private final MainActivity app;
    private final AppUi ui;
    private String gameQuery = "";
    private String gameStatus = "";
    private String gameSort = "newest";
    private String userQuery = "";
    private String userRole = "";

    AdminScreens(MainActivity activity) {
        app = activity;
        ui = activity.ui;
    }

    // ---------------------------------------------------------------- Início

    void home() {
        LinearLayout target = app.content;
        hero(target, "Painel Admin", "Gerencie jogos, solicitações e usuários do Currículo Gamer.", R.drawable.ic_shield);
        View waiting = app.progress(target);
        app.runScreen(() -> app.api.get(BASE, app.token), data -> {
            target.removeView(waiting);
            JSONObject games = data.optJSONObject("games");
            JSONObject users = data.optJSONObject("users");
            int pending = games == null ? 0 : games.optInt("avaliacao");

            LinearLayout first = ui.row();
            ui.fillRow(first, stat("Liberados", count(games, "liberado"), SUCCESS, SUCCESS_SOFT), 0);
            ui.fillRow(first, stat("Em avaliação", pending, WARNING, WARNING_SOFT), 10);
            ui.add(target, first, 16);
            LinearLayout second = ui.row();
            ui.fillRow(second, stat("Inativos", count(games, "inativo"), MUTED, SOFT), 0);
            ui.fillRow(second, stat("Usuários", count(users, "total"), ACCENT, ACCENT_SOFT), 10);
            ui.add(target, second, 10);

            ui.add(target, ui.sectionLabel("Gerenciar"), 24);
            ui.add(target, shortcut(R.drawable.ic_gamepad, "Jogos", count(games, "total") + " cadastrados",
                ACCENT, ACCENT_SOFT, 0, this::games), 10);
            ui.add(target, shortcut(R.drawable.ic_inbox, "Solicitações",
                pending == 0 ? "Nenhuma pendente" : plural(pending, "aguardando revisão", "aguardando revisão"),
                WARNING, WARNING_SOFT, pending, this::requests), 10);
            int blocked = users == null ? 0 : users.optInt("blocked");
            ui.add(target, shortcut(R.drawable.ic_people, "Usuários",
                blocked == 0 ? "Papéis e bloqueios" : plural(blocked, "bloqueado", "bloqueados"),
                ACCENT_2, 0xfff3e8ff, 0, this::users), 10);

            ui.add(target, ui.sectionLabel("Atalhos"), 24);
            Button create = ui.action("Cadastrar novo jogo", true, () -> gameForm(0));
            create.setCompoundDrawablesRelativeWithIntrinsicBounds(tinted(R.drawable.ic_add, PANEL), null, null, null);
            create.setCompoundDrawablePadding(ui.dp(8));
            ui.add(target, create, 10);
        }, failure -> {
            target.removeView(waiting);
            app.error(target, failure, app::reload);
        });
    }

    View entryCard() {
        LinearLayout card = ui.row();
        card.setBackground(ui.ripple(ui.gradient(20, NAVY, 0xff312e81, ACCENT_2)));
        ui.pad(card, 16, 16);
        card.addView(ui.badgeIcon(R.drawable.ic_shield, PANEL, 0x33ffffff, 44));
        LinearLayout labels = ui.column();
        ui.add(labels, ui.text("Painel Admin", 17, PANEL, true), 0);
        ui.add(labels, ui.text("Jogos, solicitações e usuários", 13, 0xd9ffffff, false), 2);
        ui.fillRow(card, labels, 12);
        card.addView(ui.icon(R.drawable.ic_chevron_right, PANEL, 24));
        card.setFocusable(true);
        card.setContentDescription("Abrir Painel Admin");
        card.setOnClickListener(view -> app.show(MainActivity.Screen.ADMIN));
        return card;
    }

    // ---------------------------------------------------------------- Jogos

    void games() {
        app.enter("admin:games", this::games);
        app.newContent();
        LinearLayout target = app.content;
        hero(target, "Jogos", "Cadastre, edite e publique os jogos do catálogo.", R.drawable.ic_gamepad);

        LinearLayout filters = ui.card();
        EditText search = searchField("Buscar pelo nome", gameQuery, text -> {
            gameQuery = text;
            app.reload();
        });
        ui.add(filters, search, 0);
        LinearLayout statuses = ui.row();
        String[] values = {"", "liberado", "avaliacao", "inativo"};
        String[] labels = {"Todos", "Liberados", "Em avaliação", "Inativos"};
        for (int i = 0; i < values.length; i++) {
            String value = values[i];
            statuses.addView(choiceChip(labels[i], value.equals(gameStatus), () -> {
                gameStatus = value;
                app.reload();
            }), chipSpacing(i));
        }
        ui.add(filters, horizontal(statuses), 12);
        int sortIndex = Math.max(0, indexOf(SORTS, gameSort));
        Button sort = ui.action("Ordenar: " + SORT_LABELS[sortIndex], false, () ->
            new AlertDialog.Builder(app).setTitle("Ordenar jogos")
                .setSingleChoiceItems(SORT_LABELS, indexOf(SORTS, gameSort), (dialog, which) -> {
                    dialog.dismiss();
                    gameSort = SORTS[which];
                    app.reload();
                }).show());
        ui.add(filters, sort, 12);
        ui.add(target, filters, 14);

        Button create = ui.action("Novo jogo", true, () -> gameForm(0));
        create.setCompoundDrawablesRelativeWithIntrinsicBounds(tinted(R.drawable.ic_add, PANEL), null, null, null);
        create.setCompoundDrawablePadding(ui.dp(8));
        ui.add(target, create, 12);
        LinearLayout list = ui.column();
        ui.add(target, list, 4);
        gamePage(list, 1);
    }

    private void gamePage(LinearLayout list, int page) {
        View waiting = app.progress(list);
        Uri.Builder path = Uri.parse(BASE + "/jogos").buildUpon()
            .appendQueryParameter("page", Integer.toString(page))
            .appendQueryParameter("sort", gameSort);
        if (!gameQuery.isEmpty()) path.appendQueryParameter("name", gameQuery);
        if (!gameStatus.isEmpty()) path.appendQueryParameter("status", gameStatus);
        String endpoint = path.build().toString();
        app.runScreen(() -> app.api.get(endpoint, app.token), data -> {
            list.removeView(waiting);
            JSONObject paginator = data.optJSONObject("games");
            List<JSONObject> rows = MainActivity.objects(paginator == null ? null : paginator.optJSONArray("data"));
            if (page == 1) {
                int total = paginator == null ? 0 : paginator.optInt("total");
                ui.add(list, ui.text(plural(total, "jogo encontrado", "jogos encontrados"), 13, MUTED, true), 14);
                if (rows.isEmpty()) {
                    ui.add(list, emptyState(R.drawable.ic_search, "Nenhum jogo encontrado",
                        "Ajuste a busca ou os filtros."), 10);
                    return;
                }
            }
            for (JSONObject game : rows) ui.add(list, gameRow(game), 10);
            if (paginator != null && page < paginator.optInt("last_page", 1)) {
                Button more = ui.action("Carregar mais", false, () -> { });
                more.setOnClickListener(view -> {
                    list.removeView(more);
                    gamePage(list, page + 1);
                });
                ui.add(list, more, 12);
            }
        }, failure -> {
            list.removeView(waiting);
            app.error(list, failure, () -> gamePage(list, page));
        });
    }

    private View gameRow(JSONObject game) {
        LinearLayout row = ui.row();
        row.setBackground(ui.touchable(PANEL, 18, LINE));
        row.setElevation(ui.dp(1));
        ui.pad(row, 10, 10);
        ImageView cover = app.coverView(MainActivity.value(game, "cover_url"));
        cover.setBackground(ui.rounded(SOFT, 12, 0));
        row.addView(cover, new LinearLayout.LayoutParams(ui.dp(58), ui.dp(76)));
        LinearLayout info = ui.column();
        TextView name = ui.text(MainActivity.value(game, "name"), 16, INK, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        ui.add(info, name, 0);
        String studio = MainActivity.value(game, "studio");
        if (!studio.isEmpty()) {
            TextView studioView = ui.text(studio, 13, MUTED, false);
            studioView.setSingleLine(true);
            studioView.setEllipsize(TextUtils.TruncateAt.END);
            ui.add(info, studioView, 2);
        }
        LinearLayout badges = ui.row();
        badges.addView(statusPill(MainActivity.value(game, "status")));
        String score = MainActivity.value(game, "overall_score");
        if (!score.isEmpty()) {
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
            gap.setMarginStart(ui.dp(6));
            badges.addView(ui.pill("★ " + score, ACCENT, ACCENT_SOFT), gap);
        }
        int platforms = game.optInt("platforms_count");
        if (platforms > 0) {
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
            gap.setMarginStart(ui.dp(6));
            badges.addView(ui.pill(platforms + (platforms == 1 ? " plataforma" : " plataformas"), MUTED, SOFT), gap);
        }
        ui.add(info, horizontal(badges), 8);
        ui.fillRow(row, info, 12);
        row.addView(ui.icon(R.drawable.ic_chevron_right, MUTED, 22));
        row.setFocusable(true);
        row.setContentDescription(MainActivity.value(game, "name"));
        row.setOnClickListener(view -> gameForm(game.optInt("id")));
        return row;
    }

    void gameForm(int id) {
        app.enter("admin:game:" + id, () -> gameForm(id));
        app.newContent();
        LinearLayout target = app.content;
        hero(target, id == 0 ? "Novo jogo" : "Editar jogo",
            id == 0 ? "Preencha os dados ou capture as informações do RAWG." : "Altere os dados e salve.",
            R.drawable.ic_gamepad);
        View waiting = app.progress(target);
        app.runScreen(() -> {
            JSONObject options = app.api.get(BASE + "/jogos/opcoes", app.token);
            JSONObject game = id == 0 ? new JSONObject()
                : app.api.get(BASE + "/jogos/" + id, app.token).getJSONObject("game");
            return MainActivity.json("options", options, "game", game);
        }, data -> {
            target.removeView(waiting);
            LinearLayout form = ui.column();
            ui.add(target, form, 0);
            new GameEditor(id, data.optJSONObject("options"), data.optJSONObject("game"), form).render();
        }, failure -> {
            target.removeView(waiting);
            app.error(target, failure, app::reload);
        });
    }

    /** Formulário de jogo. O estado fica em {@link #game} e a tela é redesenhada a partir dele. */
    private final class GameEditor {
        private final int id;
        private final JSONObject game;
        private final LinearLayout container;
        private final Map<Integer, String> studios = new LinkedHashMap<>();
        private final Map<Integer, String> platforms = new LinkedHashMap<>();
        private final Map<Integer, String> tags = new LinkedHashMap<>();
        private final LinkedHashMap<Integer, String> selectedPlatforms = new LinkedHashMap<>();
        private final LinkedHashSet<Integer> selectedTags = new LinkedHashSet<>();
        private final List<EditText[]> links = new ArrayList<>();
        private final Map<String, EditText> fields = new LinkedHashMap<>();
        private String status;
        private int studioId;
        private boolean subtitled;
        private boolean dubbed;
        private boolean captured;
        private LinearLayout feedback;
        private Button saveButton;

        GameEditor(int id, JSONObject options, JSONObject game, LinearLayout container) {
            this.id = id;
            this.game = game == null ? new JSONObject() : game;
            this.container = container;
            named(options == null ? null : options.optJSONArray("studios"), studios);
            named(options == null ? null : options.optJSONArray("platforms"), platforms);
            named(options == null ? null : options.optJSONArray("tags"), tags);
            readState();
        }

        private void readState() {
            status = MainActivity.value(game, "status");
            if (status.isEmpty()) status = "liberado";
            studioId = game.optInt("studio_id", 0);
            subtitled = game.optBoolean("ptbr_subtitled");
            dubbed = game.optBoolean("ptbr_dubbed");
            selectedPlatforms.clear();
            JSONObject releases = game.optJSONObject("platform_releases");
            JSONArray platformIds = game.optJSONArray("platform_ids");
            if (platformIds != null) {
                for (int i = 0; i < platformIds.length(); i++) {
                    int platform = platformIds.optInt(i);
                    if (platform <= 0) continue;
                    String date = releases == null ? "" : MainActivity.value(releases, Integer.toString(platform));
                    selectedPlatforms.put(platform, date.length() >= 10 ? date.substring(0, 10) : "");
                }
            }
            selectedTags.clear();
            JSONArray tagIds = game.optJSONArray("tag_ids");
            if (tagIds != null) {
                for (int i = 0; i < tagIds.length(); i++) if (tagIds.optInt(i) > 0) selectedTags.add(tagIds.optInt(i));
            }
        }

        void render() {
            container.removeAllViews();
            fields.clear();
            links.clear();
            feedback = ui.column();
            ui.add(container, feedback, 0);

            // Informações principais
            LinearLayout basics = section("Informações");
            String cover = MainActivity.value(game, "cover_url");
            if (!cover.isEmpty()) {
                ImageView preview = app.coverView(cover);
                preview.setBackground(ui.rounded(SOFT, 14, 0));
                basics.addView(preview, app.withMargin(ui.dp(170), 2));
            }
            field(basics, "name", "Nome do jogo", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, 12);
            label(basics, "Status", 14);
            ui.add(basics, segmented(STATUS, STATUS_LABELS, status, true, value -> status = value), 6);
            label(basics, "Estúdio", 14);
            Button studio = ui.action(studioId > 0 && studios.containsKey(studioId) ? studios.get(studioId)
                : "Selecionar estúdio", false, () -> pickStudio());
            studio.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            ui.add(basics, studio, 6);
            field(basics, "cover_url", "URL da capa", InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_CLASS_TEXT, 14);
            LinearLayout pair = ui.row();
            ui.fillRow(pair, labeled("rawg_id", "ID RAWG", InputType.TYPE_CLASS_NUMBER), 0);
            ui.fillRow(pair, labeled("age_rating", "Classificação", InputType.TYPE_CLASS_TEXT), 10);
            ui.add(basics, pair, 14);
            Button capture = ui.soft("Capturar dados do RAWG", ACCENT, ACCENT_SOFT, () -> { });
            capture.setCompoundDrawablesRelativeWithIntrinsicBounds(tinted(R.drawable.ic_sparkle, ACCENT), null, null, null);
            capture.setCompoundDrawablePadding(ui.dp(8));
            capture.setOnClickListener(view -> capture(capture));
            ui.add(basics, capture, 16);
            ui.add(basics, ui.text("Preenche apenas os campos vazios usando o nome do jogo.", 12, MUTED, false), 6);

            LinearLayout about = section("Descrição");
            EditText description = ui.input("Sobre o jogo", MainActivity.value(game, "description"), false);
            description.setMinLines(5);
            description.setGravity(Gravity.TOP | Gravity.START);
            description.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            fields.put("description", description);
            ui.add(about, description, 2);

            LinearLayout scores = section("Notas e tempo");
            int decimal = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
            grid(scores, new String[][]{
                {"metacritic_metascore", "Metacritic (0–100)"}, {"metacritic_user_score", "Usuários (0–10)"},
                {"overall_score", "Nota geral (0–10)"}, {"difficulty", "Dificuldade (0–10)"},
                {"gameplay_hours", "Horas de gameplay"}, {"hours_to_finish", "Horas para finalizar"},
            }, decimal);

            LinearLayout language = section("Idioma PT-BR");
            LinearLayout toggles = ui.row();
            CheckBox sub = ui.filter("Legendado", subtitled);
            sub.setOnCheckedChangeListener((button, checked) -> {
                subtitled = checked;
                refreshToggle(sub);
            });
            CheckBox dub = ui.filter("Dublado", dubbed);
            dub.setOnCheckedChangeListener((button, checked) -> {
                dubbed = checked;
                refreshToggle(dub);
            });
            toggles.addView(sub);
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
            gap.setMarginStart(ui.dp(8));
            toggles.addView(dub, gap);
            ui.add(language, toggles, 2);

            LinearLayout platformSection = section("Plataformas");
            if (selectedPlatforms.isEmpty()) {
                ui.add(platformSection, ui.text("Nenhuma plataforma selecionada.", 14, MUTED, false), 0);
            }
            for (Map.Entry<Integer, String> entry : selectedPlatforms.entrySet()) {
                ui.add(platformSection, platformRow(entry.getKey(), entry.getValue()), 8);
            }
            Button addPlatform = ui.action("Escolher plataformas", false, () -> pickMany("Plataformas", platforms,
                selectedPlatforms.keySet(), chosen -> {
                    collect();
                    LinkedHashMap<Integer, String> next = new LinkedHashMap<>();
                    for (Integer platform : chosen) {
                        String date = selectedPlatforms.get(platform);
                        next.put(platform, date == null ? "" : date);
                    }
                    selectedPlatforms.clear();
                    selectedPlatforms.putAll(next);
                    render();
                }));
            ui.add(platformSection, addPlatform, 12);

            LinearLayout tagSection = section("Marcadores");
            if (selectedTags.isEmpty()) {
                ui.add(tagSection, ui.text("Nenhum marcador selecionado.", 14, MUTED, false), 0);
            } else {
                FlowLayout flow = new FlowLayout(app, ui.dp(8));
                for (Integer tag : selectedTags) {
                    TextView chip = ui.pill((tags.containsKey(tag) ? tags.get(tag) : "#" + tag) + "  ×", ACCENT, ACCENT_SOFT);
                    chip.setPadding(ui.dp(12), ui.dp(7), ui.dp(12), ui.dp(7));
                    chip.setContentDescription("Remover marcador " + tags.get(tag));
                    chip.setOnClickListener(view -> {
                        collect();
                        selectedTags.remove(tag);
                        render();
                    });
                    flow.addView(chip);
                }
                ui.add(tagSection, flow, 0);
            }
            ui.add(tagSection, ui.action("Escolher marcadores", false, () -> pickMany("Marcadores", tags, selectedTags,
                chosen -> {
                    collect();
                    selectedTags.clear();
                    selectedTags.addAll(chosen);
                    render();
                })), 12);

            LinearLayout gallery = section("Galeria");
            JSONArray galleryUrls = game.optJSONArray("gallery_urls");
            List<String> urls = new ArrayList<>();
            if (galleryUrls != null) for (int i = 0; i < galleryUrls.length(); i++) urls.add(galleryUrls.optString(i));
            EditText galleryField = ui.input("Uma URL de imagem por linha", TextUtils.join("\n", urls), false);
            galleryField.setMinLines(3);
            galleryField.setGravity(Gravity.TOP | Gravity.START);
            galleryField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_VARIATION_URI);
            fields.put("gallery", galleryField);
            ui.add(gallery, galleryField, 2);

            LinearLayout linkSection = section("Links externos");
            JSONArray linkList = game.optJSONArray("external_links");
            List<JSONObject> existing = MainActivity.objects(linkList);
            if (existing.isEmpty()) existing.add(new JSONObject());
            for (JSONObject link : existing) linkRow(linkSection, MainActivity.value(link, "label"), MainActivity.value(link, "url"));
            ui.add(linkSection, ui.action("Adicionar link", false, () -> {
                collect();
                JSONArray next = linksJson(false);
                next.put(new JSONObject());
                put(game, "external_links", next);
                render();
            }), 12);

            String author = MainActivity.value(game, "created_by_name");
            String releaser = MainActivity.value(game, "released_by_name");
            if (!author.isEmpty() || !releaser.isEmpty()) {
                LinearLayout audit = ui.column();
                if (!author.isEmpty()) ui.add(audit, ui.text("Cadastrado por " + author, 13, MUTED, false), 0);
                if (!releaser.isEmpty()) ui.add(audit, ui.text("Liberado por " + releaser, 13, MUTED, false), 2);
                ui.add(container, audit, 16);
            }

            saveButton = ui.action(id == 0 ? "Cadastrar jogo" : "Salvar alterações", true, this::save);
            saveButton.setCompoundDrawablesRelativeWithIntrinsicBounds(tinted(R.drawable.ic_check, PANEL), null, null, null);
            saveButton.setCompoundDrawablePadding(ui.dp(8));
            ui.add(container, saveButton, 20);
            if (id > 0) {
                LinearLayout more = ui.row();
                if ("liberado".equals(MainActivity.value(game, "status"))) {
                    ui.fillRow(more, ui.action("Ver no app", false, () -> app.detail(
                        MainActivity.json("id", id, "name", MainActivity.value(game, "name"),
                            "cover_url", MainActivity.value(game, "cover_url")))), 0);
                }
                Button delete = ui.danger("Excluir", () -> confirm("Excluir jogo",
                    "O jogo \"" + MainActivity.value(game, "name") + "\" será removido do catálogo.", "Excluir",
                    () -> send("DELETE", BASE + "/jogos/" + id, null, null, response -> {
                        app.toast(message(response, "Jogo removido."));
                        app.goBack();
                    })));
                delete.setCompoundDrawablesRelativeWithIntrinsicBounds(tinted(R.drawable.ic_delete, DANGER), null, null, null);
                delete.setCompoundDrawablePadding(ui.dp(6));
                ui.fillRow(more, delete, more.getChildCount() == 0 ? 0 : 10);
                ui.add(container, more, 10);
            }
        }

        private void refreshToggle(CheckBox box) {
            box.setTextColor(box.isChecked() ? PANEL : INK);
            box.setBackground(box.isChecked() ? ui.ripple(ui.gradient(40, ACCENT, ACCENT_2))
                : ui.touchable(PANEL, 40, 0xffd5d9e5));
        }

        private LinearLayout section(String title) {
            LinearLayout card = ui.card();
            ui.add(card, ui.sectionLabel(title), 0);
            LinearLayout body = ui.column();
            ui.add(card, body, 10);
            ui.add(container, card, 14);
            return body;
        }

        private void label(LinearLayout target, String text, int margin) {
            ui.add(target, ui.text(text, 13, INK, true), margin);
        }

        private void field(LinearLayout target, String key, String hint, int type, int margin) {
            label(target, hint, margin);
            ui.add(target, input(key, hint, type), 6);
        }

        private View labeled(String key, String hint, int type) {
            LinearLayout column = ui.column();
            ui.add(column, ui.text(hint, 13, INK, true), 0);
            ui.add(column, input(key, hint, type), 6);
            return column;
        }

        private EditText input(String key, String hint, int type) {
            EditText input = ui.input(hint, MainActivity.value(game, key), true);
            input.setInputType(type);
            fields.put(key, input);
            return input;
        }

        private void grid(LinearLayout target, String[][] entries, int type) {
            for (int i = 0; i < entries.length; i += 2) {
                LinearLayout row = ui.row();
                row.setGravity(Gravity.BOTTOM);
                ui.fillRow(row, labeled(entries[i][0], entries[i][1], type), 0);
                if (i + 1 < entries.length) ui.fillRow(row, labeled(entries[i + 1][0], entries[i + 1][1], type), 10);
                ui.add(target, row, i == 0 ? 0 : 12);
            }
        }

        private View platformRow(int platform, String date) {
            LinearLayout row = ui.row();
            row.setBackground(ui.rounded(SOFT, 14, 0));
            ui.pad(row, 12, 6);
            LinearLayout labels = ui.column();
            ui.add(labels, ui.text(platforms.containsKey(platform) ? platforms.get(platform) : "#" + platform, 15, INK, true), 0);
            ui.fillRow(row, labels, 0);
            Button when = ui.soft(date.isEmpty() ? "Data de lançamento" : displayDate(date), date.isEmpty() ? MUTED : ACCENT,
                PANEL, () -> pickDate(platform, date));
            when.setTextSize(13);
            row.addView(when);
            ImageView remove = ui.iconButton(R.drawable.ic_close, "Remover plataforma", () -> {
                collect();
                selectedPlatforms.remove(platform);
                render();
            });
            remove.setBackground(ui.touchable(PANEL, 22, 0));
            LinearLayout.LayoutParams removePosition = new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40));
            removePosition.setMarginStart(ui.dp(6));
            row.addView(remove, removePosition);
            return row;
        }

        private void pickDate(int platform, String current) {
            Calendar calendar = Calendar.getInstance();
            int year = calendar.get(Calendar.YEAR);
            int month = calendar.get(Calendar.MONTH);
            int day = calendar.get(Calendar.DAY_OF_MONTH);
            if (current.length() >= 10) {
                try {
                    year = Integer.parseInt(current.substring(0, 4));
                    month = Integer.parseInt(current.substring(5, 7)) - 1;
                    day = Integer.parseInt(current.substring(8, 10));
                } catch (NumberFormatException ignored) {
                    // Mantém a data atual como ponto de partida.
                }
            }
            DatePickerDialog dialog = new DatePickerDialog(app, (picker, y, m, d) -> {
                collect();
                selectedPlatforms.put(platform, String.format(Locale.ROOT, "%04d-%02d-%02d", y, m + 1, d));
                render();
            }, year, month, day);
            dialog.setButton(DatePickerDialog.BUTTON_NEUTRAL, "Limpar", (ignored, which) -> {
                collect();
                selectedPlatforms.put(platform, "");
                render();
            });
            dialog.show();
        }

        private void linkRow(LinearLayout target, String label, String url) {
            LinearLayout row = ui.column();
            row.setBackground(ui.rounded(SOFT, 14, 0));
            ui.pad(row, 10, 10);
            EditText labelField = ui.input("Título (ex.: Steam)", label, true);
            EditText urlField = ui.input("https://", url, true);
            urlField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            labelField.setBackground(ui.rounded(PANEL, 12, LINE));
            urlField.setBackground(ui.rounded(PANEL, 12, LINE));
            ui.add(row, labelField, 0);
            ui.add(row, urlField, 8);
            EditText[] pair = {labelField, urlField};
            links.add(pair);
            Button remove = ui.soft("Remover link", DANGER, PANEL, () -> {
                links.remove(pair);
                collect();
                render();
            });
            remove.setTextSize(13);
            ui.inline(row, remove, 8);
            ui.add(target, row, 8);
        }

        /** Copia os valores digitados para {@link #game}. */
        private void collect() {
            for (Map.Entry<String, EditText> entry : fields.entrySet()) {
                if (entry.getKey().equals("gallery")) continue;
                put(game, entry.getKey(), entry.getValue().getText().toString().trim());
            }
            EditText galleryField = fields.get("gallery");
            if (galleryField != null) {
                JSONArray urls = new JSONArray();
                for (String line : galleryField.getText().toString().split("\\s*\\n\\s*")) {
                    if (!line.trim().isEmpty()) urls.put(line.trim());
                }
                put(game, "gallery_urls", urls);
            }
            put(game, "external_links", linksJson(false));
            put(game, "status", status);
            put(game, "studio_id", studioId > 0 ? studioId : JSONObject.NULL);
            put(game, "ptbr_subtitled", subtitled);
            put(game, "ptbr_dubbed", dubbed);
            JSONArray platformIds = new JSONArray();
            JSONObject releases = new JSONObject();
            for (Map.Entry<Integer, String> entry : selectedPlatforms.entrySet()) {
                platformIds.put(entry.getKey());
                if (!entry.getValue().isEmpty()) put(releases, Integer.toString(entry.getKey()), entry.getValue());
            }
            put(game, "platform_ids", platformIds);
            put(game, "platform_releases", releases);
            JSONArray tagIds = new JSONArray();
            for (Integer tag : selectedTags) tagIds.put(tag);
            put(game, "tag_ids", tagIds);
        }

        private JSONArray linksJson(boolean onlyFilled) {
            JSONArray result = new JSONArray();
            for (EditText[] pair : links) {
                String label = pair[0].getText().toString().trim();
                String url = pair[1].getText().toString().trim();
                if (onlyFilled && label.isEmpty() && url.isEmpty()) continue;
                result.put(MainActivity.json("label", label, "url", url));
            }
            return result;
        }

        private JSONObject payload() {
            collect();
            JSONObject body = new JSONObject();
            String[] keys = {"name", "rawg_id", "cover_url", "age_rating", "description", "metacritic_metascore",
                "metacritic_user_score", "overall_score", "difficulty", "gameplay_hours", "hours_to_finish"};
            for (String key : keys) {
                String text = MainActivity.value(game, key);
                if (!key.equals("name") && !key.equals("description") && !key.equals("cover_url")
                    && !key.equals("age_rating")) {
                    text = text.replace(',', '.');
                }
                put(body, key, text);
            }
            for (String key : new String[]{"status", "studio_id", "ptbr_subtitled", "ptbr_dubbed", "platform_ids",
                "platform_releases", "tag_ids", "gallery_urls"}) {
                put(body, key, game.opt(key));
            }
            put(body, "external_links", linksJson(true));
            put(body, "no_enrich", true);
            put(body, "from_capture", captured);
            return body;
        }

        private void capture(Button trigger) {
            JSONObject body = payload();
            if (MainActivity.value(body, "name").isEmpty()) {
                showErrors("Informe o nome do jogo antes de capturar.", null);
                return;
            }
            send("POST", BASE + "/jogos/capturar", body, trigger, response -> {
                JSONObject data = response.optJSONObject("data");
                if (data == null) return;
                rememberNames(data.optJSONArray("tags_meta"), tags);
                rememberNames(data.optJSONArray("platforms_meta"), platforms);
                int studio = data.optInt("studio_id", 0);
                String studioName = MainActivity.value(data, "studio_name");
                if (studio > 0 && !studioName.isEmpty()) studios.put(studio, studioName);
                String[] copied = {"rawg_id", "metacritic_metascore", "metacritic_user_score", "cover_url",
                    "description", "studio_id", "tag_ids", "platform_ids", "platform_releases"};
                for (String key : copied) if (data.has(key) && !data.isNull(key)) put(game, key, data.opt(key));
                readState();
                status = MainActivity.value(game, "status").isEmpty() ? "liberado" : MainActivity.value(game, "status");
                captured = true;
                render();
                app.toast("Dados do RAWG aplicados. Revise e salve.");
            });
        }

        private void save() {
            JSONObject body = payload();
            String method = id == 0 ? "POST" : "PUT";
            String path = id == 0 ? BASE + "/jogos" : BASE + "/jogos/" + id;
            feedback.removeAllViews();
            send(method, path, body, saveButton, response -> {
                app.toast(message(response, "Jogo salvo."));
                int saved = response.optInt("id", id);
                if (id == 0 && saved > 0) {
                    app.replaceCurrentPage();
                    gameForm(saved);
                } else {
                    app.reload();
                }
            }, this::showErrors);
        }

        private void showErrors(ApiClient.HttpError error) {
            showErrors(error.getMessage(), error.errors);
        }

        private void showErrors(String message, JSONObject errors) {
            feedback.removeAllViews();
            LinearLayout box = ui.column();
            box.setBackground(ui.rounded(DANGER_SOFT, 16, 0));
            ui.pad(box, 14, 12);
            ui.add(box, ui.text("Não foi possível salvar", 15, DANGER, true), 0);
            Set<String> messages = new LinkedHashSet<>();
            if (errors != null) {
                Iterator<String> keys = errors.keys();
                while (keys.hasNext()) {
                    JSONArray list = errors.optJSONArray(keys.next());
                    if (list != null) for (int i = 0; i < list.length(); i++) messages.add(list.optString(i));
                }
            }
            if (messages.isEmpty()) messages.add(message);
            for (String item : messages) ui.add(box, ui.text("• " + item, 14, 0xff7f1d1d, false), 4);
            ui.add(feedback, box, 14);
            app.scroll.smoothScrollTo(0, 0);
        }

        private void pickStudio() {
            collect();
            Map<Integer, String> choices = new LinkedHashMap<>();
            choices.put(0, "Sem estúdio");
            choices.putAll(studios);
            pickOne("Estúdio", choices, studioId, chosen -> {
                studioId = chosen;
                render();
            });
        }
    }

    // ---------------------------------------------------------------- Solicitações

    void requests() {
        app.enter("admin:requests", this::requests);
        app.newContent();
        LinearLayout target = app.content;
        hero(target, "Solicitações", "Jogos enviados pela comunidade aguardando revisão.", R.drawable.ic_inbox);
        View waiting = app.progress(target);
        app.runScreen(() -> app.api.get(BASE + "/solicitacoes", app.token), data -> {
            target.removeView(waiting);
            List<JSONObject> items = MainActivity.objects(data.optJSONArray("requests"));
            if (items.isEmpty()) {
                ui.add(target, emptyState(R.drawable.ic_check, "Tudo em dia!", "Nenhuma solicitação aguardando revisão."), 16);
                return;
            }
            ui.add(target, ui.text(plural(items.size(), "solicitação pendente", "solicitações pendentes"), 13, MUTED, true), 16);
            for (JSONObject item : items) ui.add(target, requestCard(item), 10);
        }, failure -> {
            target.removeView(waiting);
            app.error(target, failure, app::reload);
        });
    }

    private View requestCard(JSONObject item) {
        int id = item.optInt("id");
        String name = MainActivity.value(item, "name");
        LinearLayout card = ui.card();
        LinearLayout top = ui.row();
        top.setGravity(Gravity.TOP);
        ImageView cover = app.coverView(MainActivity.value(item, "cover_url"));
        cover.setBackground(ui.rounded(SOFT, 12, 0));
        top.addView(cover, new LinearLayout.LayoutParams(ui.dp(64), ui.dp(84)));
        LinearLayout info = ui.column();
        ui.add(info, ui.text(name, 16, INK, true), 0);
        String studio = MainActivity.value(item, "studio");
        if (!studio.isEmpty()) ui.add(info, ui.text(studio, 13, MUTED, false), 2);
        String author = MainActivity.value(item, "created_by");
        String date = displayDate(MainActivity.value(item, "created_at"));
        String sent = (author.isEmpty() ? "Enviado" : "Por " + author) + (date.isEmpty() ? "" : " · " + date);
        ui.add(info, ui.text(sent, 12, MUTED, false), 6);
        ui.inline(info, statusPill("avaliacao"), 8);
        ui.fillRow(top, info, 12);
        ui.add(card, top, 0);

        LinearLayout actions = ui.row();
        Button release = ui.action("Liberar", true, () -> { });
        release.setOnClickListener(view -> send("PUT", BASE + "/solicitacoes/" + id + "/liberar", null, release,
            response -> {
                app.toast(message(response, "Jogo liberado."));
                app.reload();
            }));
        ui.fillRow(actions, release, 0);
        ui.fillRow(actions, ui.action("Revisar", false, () -> gameForm(id)), 8);
        ImageView delete = ui.iconButton(R.drawable.ic_delete, "Excluir solicitação", () -> confirm(
            "Excluir solicitação", "A solicitação \"" + name + "\" será removida.", "Excluir",
            () -> send("DELETE", BASE + "/solicitacoes/" + id, null, null, response -> {
                app.toast(message(response, "Solicitação removida."));
                app.reload();
            })));
        delete.setColorFilter(DANGER);
        delete.setBackground(ui.touchable(DANGER_SOFT, 22, 0));
        LinearLayout.LayoutParams deletePosition = new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48));
        deletePosition.setMarginStart(ui.dp(8));
        actions.addView(delete, deletePosition);
        ui.add(card, actions, 14);
        return card;
    }

    // ---------------------------------------------------------------- Usuários

    void users() {
        app.enter("admin:users", this::users);
        app.newContent();
        LinearLayout target = app.content;
        hero(target, "Usuários", "Ajuste nomes, papéis e bloqueios das contas.", R.drawable.ic_people);
        LinearLayout filters = ui.card();
        ui.add(filters, searchField("Nome ou e-mail", userQuery, text -> {
            userQuery = text;
            app.reload();
        }), 0);
        LinearLayout roles = ui.row();
        String[] values = {"", "co.mum", "moderador", "admin"};
        String[] labels = {"Todos", "Comuns", "Moderadores", "Admins"};
        for (int i = 0; i < values.length; i++) {
            String value = values[i];
            roles.addView(choiceChip(labels[i], value.equals(userRole), () -> {
                userRole = value;
                app.reload();
            }), chipSpacing(i));
        }
        ui.add(filters, horizontal(roles), 12);
        ui.add(target, filters, 14);
        LinearLayout list = ui.column();
        ui.add(target, list, 4);
        userPage(list, 1);
    }

    private void userPage(LinearLayout list, int page) {
        View waiting = app.progress(list);
        Uri.Builder path = Uri.parse(BASE + "/usuarios").buildUpon().appendQueryParameter("page", Integer.toString(page));
        if (!userQuery.isEmpty()) path.appendQueryParameter("q", userQuery);
        if (!userRole.isEmpty()) path.appendQueryParameter("role", userRole);
        String endpoint = path.build().toString();
        app.runScreen(() -> app.api.get(endpoint, app.token), data -> {
            list.removeView(waiting);
            JSONObject paginator = data.optJSONObject("users");
            List<JSONObject> rows = MainActivity.objects(paginator == null ? null : paginator.optJSONArray("data"));
            if (page == 1) {
                int total = paginator == null ? 0 : paginator.optInt("total");
                ui.add(list, ui.text(plural(total, "usuário", "usuários"), 13, MUTED, true), 14);
                if (rows.isEmpty()) {
                    ui.add(list, emptyState(R.drawable.ic_search, "Nenhum usuário encontrado", "Ajuste a busca."), 10);
                    return;
                }
            }
            for (JSONObject user : rows) ui.add(list, userRow(user), 10);
            if (paginator != null && page < paginator.optInt("last_page", 1)) {
                Button more = ui.action("Carregar mais", false, () -> { });
                more.setOnClickListener(view -> {
                    list.removeView(more);
                    userPage(list, page + 1);
                });
                ui.add(list, more, 12);
            }
        }, failure -> {
            list.removeView(waiting);
            app.error(list, failure, () -> userPage(list, page));
        });
    }

    private View userRow(JSONObject user) {
        LinearLayout row = ui.row();
        row.setBackground(ui.touchable(PANEL, 18, LINE));
        row.setElevation(ui.dp(1));
        ui.pad(row, 12, 12);
        row.addView(avatar(user, 46));
        LinearLayout info = ui.column();
        TextView name = ui.text(MainActivity.value(user, "name"), 16, INK, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        ui.add(info, name, 0);
        TextView email = ui.text(MainActivity.value(user, "email"), 13, MUTED, false);
        email.setSingleLine(true);
        email.setEllipsize(TextUtils.TruncateAt.END);
        ui.add(info, email, 2);
        LinearLayout badges = ui.row();
        badges.addView(rolePill(MainActivity.value(user, "role")));
        if (user.optBoolean("is_blocked")) {
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
            gap.setMarginStart(ui.dp(6));
            badges.addView(ui.pill("Bloqueado", DANGER, DANGER_SOFT), gap);
        }
        ui.add(info, badges, 8);
        ui.fillRow(row, info, 12);
        row.addView(ui.icon(R.drawable.ic_chevron_right, MUTED, 22));
        row.setFocusable(true);
        row.setOnClickListener(view -> userForm(user.optInt("id")));
        return row;
    }

    void userForm(int id) {
        app.enter("admin:user:" + id, () -> userForm(id));
        app.newContent();
        LinearLayout target = app.content;
        View waiting = app.progress(target);
        app.runScreen(() -> app.api.get(BASE + "/usuarios/" + id, app.token), data -> {
            target.removeView(waiting);
            JSONObject user = data.optJSONObject("user");
            JSONObject abilities = data.optJSONObject("abilities");
            JSONObject flags = data.optJSONObject("ui");
            boolean readOnly = data.optBoolean("readOnly");
            boolean lockRole = flags != null && flags.optBoolean("lockRole");

            LinearLayout profile = ui.column();
            profile.setGravity(Gravity.CENTER_HORIZONTAL);
            profile.setBackground(ui.gradient(24, NAVY, 0xff312e81, ACCENT_2));
            ui.pad(profile, 20, 24);
            View photo = avatar(user, 84);
            LinearLayout.LayoutParams photoPosition = new LinearLayout.LayoutParams(ui.dp(84), ui.dp(84));
            photoPosition.gravity = Gravity.CENTER_HORIZONTAL;
            profile.addView(photo, photoPosition);
            TextView name = ui.text(MainActivity.value(user, "name"), 22, PANEL, true);
            name.setGravity(Gravity.CENTER);
            ui.add(profile, name, 12);
            TextView email = ui.text(MainActivity.value(user, "email"), 14, 0xd9ffffff, false);
            email.setGravity(Gravity.CENTER);
            email.setTextIsSelectable(true);
            ui.add(profile, email, 2);
            LinearLayout badges = ui.row();
            badges.setGravity(Gravity.CENTER);
            badges.addView(rolePill(MainActivity.value(user, "role")));
            if (user != null && user.optBoolean("is_blocked")) {
                LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
                gap.setMarginStart(ui.dp(6));
                badges.addView(ui.pill("Bloqueado", DANGER, DANGER_SOFT), gap);
            }
            ui.add(profile, badges, 12);
            ui.add(target, profile, 0);

            LinearLayout form = ui.card();
            ui.add(form, ui.sectionLabel("Dados da conta"), 0);
            ui.add(form, ui.text("Nome", 13, INK, true), 12);
            EditText nameField = ui.input("Nome", MainActivity.value(user, "name"), true);
            nameField.setEnabled(!readOnly);
            ui.add(form, nameField, 6);
            ui.add(form, ui.text("Nível de acesso", 13, INK, true), 14);
            List<String> allowedValues = new ArrayList<>();
            List<String> allowedLabels = new ArrayList<>();
            JSONArray allowed = data.optJSONArray("allowedRoles");
            for (int i = 0; allowed != null && i < allowed.length(); i++) {
                String value = allowed.optString(i);
                allowedValues.add(value);
                allowedLabels.add(roleLabel(value));
            }
            String current = MainActivity.value(user, "role");
            if (!allowedValues.contains(current)) {
                allowedValues.add(current);
                allowedLabels.add(roleLabel(current));
            }
            String[] chosenRole = {current};
            ui.add(form, segmented(allowedValues.toArray(new String[0]), allowedLabels.toArray(new String[0]), current,
                !readOnly && !lockRole, value -> chosenRole[0] = value), 6);
            String reason = flags == null ? "" : MainActivity.value(flags, "lockRoleReason");
            if (readOnly) reason = "Moderadores não podem alterar contas de administradores.";
            if (!reason.isEmpty()) ui.add(form, ui.text(reason, 12, MUTED, false), 6);
            ui.add(target, form, 14);

            if (!readOnly) {
                Button save = ui.action("Salvar alterações", true, () -> { });
                save.setOnClickListener(view -> send("PUT", BASE + "/usuarios/" + id,
                    MainActivity.json("name", nameField.getText().toString().trim(), "role", chosenRole[0]), save,
                    response -> {
                        app.toast(message(response, "Usuário atualizado."));
                        app.reload();
                    }));
                ui.add(target, save, 18);
            }
            if (abilities != null && abilities.optBoolean("canBlock")) {
                boolean blocked = user != null && user.optBoolean("is_blocked");
                Runnable toggle = () -> send("PUT", BASE + "/usuarios/" + id + (blocked ? "/desbloquear" : "/bloquear"),
                    null, null, response -> {
                        app.toast(message(response, blocked ? "Bloqueio removido." : "Usuário bloqueado."));
                        app.reload();
                    });
                Button block = blocked
                    ? ui.soft("Remover bloqueio", SUCCESS, SUCCESS_SOFT, toggle)
                    : ui.danger("Bloquear usuário", () -> confirm("Bloquear usuário",
                        MainActivity.value(user, "name") + " não poderá mais entrar no Currículo Gamer.", "Bloquear", toggle));
                ui.add(target, block, 10);
            }
        }, failure -> {
            target.removeView(waiting);
            app.error(target, failure, app::reload);
        });
    }

    // ---------------------------------------------------------------- Componentes

    private void hero(LinearLayout target, String title, String subtitle, int icon) {
        LinearLayout card = ui.column();
        card.setBackground(ui.gradient(24, NAVY, 0xff312e81, ACCENT_2));
        card.setElevation(ui.dp(3));
        ui.pad(card, 20, 20);
        LinearLayout top = ui.row();
        top.addView(ui.badgeIcon(icon, PANEL, 0x33ffffff, 44));
        TextView eyebrow = ui.text("PAINEL ADMIN", 11, 0xccffffff, true);
        eyebrow.setLetterSpacing(0.14f);
        ui.fillRow(top, eyebrow, 12);
        ui.add(card, top, 0);
        ui.add(card, ui.text(title, 26, PANEL, true), 14);
        if (!subtitle.isEmpty()) ui.add(card, ui.text(subtitle, 14, 0xd9ffffff, false), 4);
        ui.add(target, card, 0);
    }

    private View stat(String label, int value, int color, int background) {
        LinearLayout tile = ui.column();
        tile.setBackground(ui.rounded(PANEL, 18, LINE));
        tile.setElevation(ui.dp(1));
        ui.pad(tile, 14, 14);
        View dot = new View(app);
        GradientDrawable accent = ui.gradient(3, color, background == SOFT ? color : ACCENT_2);
        dot.setBackground(accent);
        tile.addView(dot, new LinearLayout.LayoutParams(ui.dp(26), ui.dp(5)));
        ui.add(tile, ui.text(String.format(Locale.forLanguageTag("pt-BR"), "%,d", value), 28, INK, true), 10);
        ui.add(tile, ui.text(label, 13, MUTED, true), 0);
        return tile;
    }

    private View shortcut(int icon, String title, String subtitle, int color, int background, int badge, Runnable open) {
        LinearLayout row = ui.row();
        row.setBackground(ui.touchable(PANEL, 18, LINE));
        row.setElevation(ui.dp(1));
        ui.pad(row, 14, 14);
        row.addView(ui.badgeIcon(icon, color, background, 48));
        LinearLayout labels = ui.column();
        ui.add(labels, ui.text(title, 17, INK, true), 0);
        ui.add(labels, ui.text(subtitle, 13, MUTED, false), 2);
        ui.fillRow(row, labels, 14);
        if (badge > 0) {
            TextView count = ui.pill(Integer.toString(badge), PANEL, WARNING);
            LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(-2, -2);
            position.setMarginEnd(ui.dp(6));
            row.addView(count, position);
        }
        row.addView(ui.icon(R.drawable.ic_chevron_right, MUTED, 24));
        row.setFocusable(true);
        row.setContentDescription(title + ", " + subtitle);
        row.setOnClickListener(view -> open.run());
        return row;
    }

    private View emptyState(int icon, String title, String subtitle) {
        LinearLayout card = ui.card();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        ui.pad(card, 20, 28);
        ImageView image = ui.badgeIcon(icon, ACCENT, ACCENT_SOFT, 56);
        card.addView(image);
        TextView heading = ui.text(title, 17, INK, true);
        heading.setGravity(Gravity.CENTER);
        ui.add(card, heading, 12);
        TextView detail = ui.text(subtitle, 14, MUTED, false);
        detail.setGravity(Gravity.CENTER);
        ui.add(card, detail, 4);
        return card;
    }

    private EditText searchField(String hint, String value, Consumer<String> submit) {
        EditText search = ui.input(hint, value, true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(tinted(R.drawable.ic_search, MUTED), null, null, null);
        search.setCompoundDrawablePadding(ui.dp(10));
        search.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            InputMethodManager keyboard = app.getSystemService(InputMethodManager.class);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(view.getWindowToken(), 0);
            submit.accept(search.getText().toString().trim());
            return true;
        });
        return search;
    }

    private TextView choiceChip(String label, boolean selected, Runnable onClick) {
        TextView chip = ui.text(label, 14, selected ? PANEL : INK, true);
        chip.setGravity(Gravity.CENTER);
        chip.setMinHeight(ui.dp(40));
        chip.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
        chip.setBackground(selected ? ui.ripple(ui.gradient(40, ACCENT, ACCENT_2)) : ui.touchable(SOFT, 40, 0));
        chip.setFocusable(true);
        chip.setSelected(selected);
        chip.setOnClickListener(view -> onClick.run());
        return chip;
    }

    private LinearLayout.LayoutParams chipSpacing(int index) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        if (index > 0) params.setMarginStart(ui.dp(8));
        return params;
    }

    private View horizontal(View child) {
        HorizontalScrollView scroller = new HorizontalScrollView(app);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.addView(child);
        return scroller;
    }

    private LinearLayout segmented(String[] values, String[] labels, String selected, boolean enabled,
                                   Consumer<String> change) {
        LinearLayout group = ui.row();
        group.setBackground(ui.rounded(SOFT, 14, 0));
        group.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        List<TextView> options = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            String value = values[i];
            TextView option = ui.text(labels[i], 13, INK, true);
            option.setGravity(Gravity.CENTER);
            option.setMinHeight(ui.dp(40));
            option.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
            option.setTag(value);
            option.setEnabled(enabled);
            options.add(option);
            ui.fillRow(group, option, i == 0 ? 0 : 4);
        }
        Consumer<String> paint = current -> {
            for (TextView option : options) {
                boolean on = current.equals(option.getTag());
                option.setSelected(on);
                option.setTextColor(on ? ACCENT : (enabled ? MUTED : 0xffa1a8b8));
                option.setBackground(on ? ui.rounded(PANEL, 11, 0) : null);
                option.setElevation(on ? ui.dp(1) : 0);
            }
        };
        for (TextView option : options) {
            option.setOnClickListener(view -> {
                String value = (String) view.getTag();
                paint.accept(value);
                change.accept(value);
            });
        }
        paint.accept(selected);
        group.setAlpha(enabled ? 1f : .7f);
        return group;
    }

    private TextView statusPill(String status) {
        return switch (status) {
            case "liberado" -> ui.pill("Liberado", SUCCESS, SUCCESS_SOFT);
            case "avaliacao" -> ui.pill("Em avaliação", WARNING, WARNING_SOFT);
            case "inativo" -> ui.pill("Inativo", MUTED, SOFT);
            default -> ui.pill(status.isEmpty() ? "—" : status, MUTED, SOFT);
        };
    }

    private TextView rolePill(String role) {
        return switch (role) {
            case "admin" -> ui.pill("Admin", ACCENT_2, 0xfff3e8ff);
            case "moderador" -> ui.pill("Moderador", ACCENT, ACCENT_SOFT);
            default -> ui.pill("Comum", MUTED, SOFT);
        };
    }

    private View avatar(JSONObject user, int size) {
        String url = MainActivity.value(user, "avatar_url");
        if (!url.isEmpty()) {
            ImageView image = app.coverView(url);
            image.setBackground(ui.rounded(SOFT, size / 2, 0));
            image.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(size), ui.dp(size)));
            return image;
        }
        String name = MainActivity.value(user, "name").trim();
        TextView initials = ui.text(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT),
            Math.round(size * .4f), PANEL, true);
        initials.setGravity(Gravity.CENTER);
        initials.setBackground(ui.gradient(size / 2, ACCENT, ACCENT_2));
        initials.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(size), ui.dp(size)));
        return initials;
    }

    private android.graphics.drawable.Drawable tinted(int resource, int color) {
        android.graphics.drawable.Drawable drawable = app.getDrawable(resource);
        if (drawable == null) return null;
        drawable = drawable.mutate();
        drawable.setTint(color);
        int size = ui.dp(20);
        drawable.setBounds(0, 0, size, size);
        return drawable;
    }

    private void confirm(String title, String message, String action, Runnable onConfirm) {
        new AlertDialog.Builder(app).setTitle(title).setMessage(message)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton(action, (dialog, which) -> onConfirm.run())
            .show();
    }

    private void pickOne(String title, Map<Integer, String> choices, int selected, Consumer<Integer> done) {
        AlertDialog[] dialog = new AlertDialog[1];
        LinearLayout list = ui.column();
        for (Map.Entry<Integer, String> entry : choices.entrySet()) {
            TextView option = ui.text(entry.getValue(), 15, entry.getKey() == selected ? ACCENT : INK,
                entry.getKey() == selected);
            option.setMinHeight(ui.dp(46));
            option.setGravity(Gravity.CENTER_VERTICAL);
            option.setPadding(ui.dp(12), 0, ui.dp(12), 0);
            option.setBackground(ui.touchable(entry.getKey() == selected ? ACCENT_SOFT : PANEL, 10, 0));
            option.setTag(entry.getValue().toLowerCase(Locale.ROOT));
            option.setOnClickListener(view -> {
                dialog[0].dismiss();
                done.accept(entry.getKey());
            });
            list.addView(option);
        }
        dialog[0] = searchDialog(title, list, null);
    }

    private void pickMany(String title, Map<Integer, String> choices, Set<Integer> selected, Consumer<Set<Integer>> done) {
        LinkedHashSet<Integer> chosen = new LinkedHashSet<>(selected);
        LinearLayout list = ui.column();
        List<Map.Entry<Integer, String>> ordered = new ArrayList<>(choices.entrySet());
        Collator collator = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
        ordered.sort((left, right) -> {
            boolean a = selected.contains(left.getKey());
            boolean b = selected.contains(right.getKey());
            if (a != b) return a ? -1 : 1;
            return collator.compare(left.getValue(), right.getValue());
        });
        for (Map.Entry<Integer, String> entry : ordered) {
            CheckBox option = new CheckBox(app);
            option.setText(entry.getValue());
            option.setTextSize(15);
            option.setTextColor(INK);
            option.setMinHeight(ui.dp(46));
            option.setChecked(chosen.contains(entry.getKey()));
            option.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            option.setTag(entry.getValue().toLowerCase(Locale.ROOT));
            option.setOnCheckedChangeListener((button, checked) -> {
                if (checked) chosen.add(entry.getKey());
                else chosen.remove(entry.getKey());
            });
            list.addView(option);
        }
        searchDialog(title, list, () -> done.accept(chosen));
    }

    private AlertDialog searchDialog(String title, LinearLayout list, Runnable confirm) {
        LinearLayout body = ui.column();
        ui.pad(body, 20, 6);
        EditText filter = ui.input("Filtrar", "", true);
        filter.setCompoundDrawablesRelativeWithIntrinsicBounds(tinted(R.drawable.ic_search, MUTED), null, null, null);
        filter.setCompoundDrawablePadding(ui.dp(10));
        ui.add(body, filter, 0);
        ScrollView scroller = new ScrollView(app);
        scroller.addView(list);
        int height = Math.min(ui.dp(380), Math.round(app.getResources().getDisplayMetrics().heightPixels * .5f));
        body.addView(scroller, app.withMargin(height, 8));
        filter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable text) {
                String term = text.toString().trim().toLowerCase(Locale.ROOT);
                for (int i = 0; i < list.getChildCount(); i++) {
                    View option = list.getChildAt(i);
                    Object tag = option.getTag();
                    option.setVisibility(term.isEmpty() || (tag != null && tag.toString().contains(term))
                        ? View.VISIBLE : View.GONE);
                }
            }
        });
        AlertDialog.Builder builder = new AlertDialog.Builder(app).setTitle(title).setView(body)
            .setNegativeButton("Cancelar", null);
        if (confirm != null) builder.setPositiveButton("Aplicar", (dialog, which) -> confirm.run());
        return builder.show();
    }

    /** Envia uma alteração; erros de validação vão para {@code invalid}, os demais viram aviso. */
    private void send(String method, String path, JSONObject body, Button trigger, Consumer<JSONObject> done) {
        send(method, path, body, trigger, done, error -> app.toast(error.getMessage()));
    }

    private void send(String method, String path, JSONObject body, Button trigger, Consumer<JSONObject> done,
                      Consumer<ApiClient.HttpError> invalid) {
        CharSequence label = trigger == null ? null : trigger.getText();
        if (trigger != null) {
            if (!trigger.isEnabled()) return;
            trigger.setEnabled(false);
            trigger.setAlpha(.6f);
            trigger.setText("Aguarde…");
        }
        String credential = app.token;
        app.runScreen(() -> app.api.request(method, path, credential, body), response -> {
            restore(trigger, label);
            done.accept(response);
        }, failure -> {
            restore(trigger, label);
            if (failure instanceof ApiClient.HttpError http && http.status == 401) {
                app.error(app.content, failure, app::reload);
            } else if (failure instanceof ApiClient.HttpError http && (http.status == 422 || http.status == 403)) {
                invalid.accept(http);
            } else if (failure instanceof ApiClient.HttpError) {
                app.toast(failure.getMessage());
            } else {
                app.toast("Não foi possível conectar ao Currículo Gamer.");
            }
        });
    }

    private static void restore(Button trigger, CharSequence label) {
        if (trigger == null) return;
        trigger.setEnabled(true);
        trigger.setAlpha(1f);
        trigger.setText(label);
    }

    // ---------------------------------------------------------------- Utilitários

    private static void named(JSONArray list, Map<Integer, String> target) {
        for (JSONObject item : MainActivity.objects(list)) {
            int key = item.optInt("id");
            if (key > 0) target.put(key, MainActivity.value(item, "name"));
        }
    }

    private static void rememberNames(JSONArray list, Map<Integer, String> target) {
        named(list, target);
    }

    private static void put(JSONObject target, String key, Object value) {
        try {
            target.put(key, value == null ? JSONObject.NULL : value);
        } catch (JSONException error) {
            throw new IllegalArgumentException(error);
        }
    }

    private static int count(JSONObject data, String key) {
        return data == null ? 0 : data.optInt(key);
    }

    private static String plural(int count, String singular, String plural) {
        return String.format(Locale.forLanguageTag("pt-BR"), "%,d %s", count, count == 1 ? singular : plural);
    }

    private static String message(JSONObject response, String fallback) {
        String text = MainActivity.value(response, "message");
        return text.isEmpty() ? fallback : text;
    }

    private static String roleLabel(String role) {
        int index = indexOf(ROLES, role);
        return index < 0 ? role : ROLE_LABELS[index];
    }

    private static int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return i;
        return -1;
    }

    private static String displayDate(String value) {
        if (value == null || value.length() < 10) return "";
        return value.substring(8, 10) + "/" + value.substring(5, 7) + "/" + value.substring(0, 4);
    }
}
