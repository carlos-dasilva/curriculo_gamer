<?php

namespace App\Domain\Games\Http\Controllers;

use Illuminate\Routing\Controller;
use Inertia\Inertia;
use Illuminate\Http\Request;
use Illuminate\Http\JsonResponse;
use App\Models\Studio;
use App\Models\Platform;
use App\Models\Tag;
use App\Models\Game;
use App\Models\GameImage;
use App\Models\GameLink;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Str;
use Illuminate\Support\Facades\Log;
use Illuminate\Http\RedirectResponse;
use Illuminate\Validation\ValidationException;
use App\Domain\Games\Http\Requests\StoreGameRequest;
use App\Domain\Games\Services\RawgImporter;
use App\Domain\Games\Services\N8nWebhookNotifier;

class GameController extends Controller
{
    public function index()
    {
        [$query, $filters, $sorts] = $this->adminListing(request());
        $games = $query->paginate(15)->withQueryString();

        return Inertia::render('Admin/Games/Index', [
            'games' => $games,
            'filters' => $filters,
            'sortOptions' => collect($sorts)->map(fn ($option, $value) => [
                'value' => $value,
                'label' => $option[0],
            ])->values(),
        ]);
    }

    /**
     * Consulta compartilhada pela listagem administrativa do site e do app Android.
     *
     * @return array{0: \Illuminate\Database\Eloquent\Builder, 1: array, 2: array}
     */
    public function adminListing(Request $request): array
    {
        $name = trim((string) $request->query('name', ''));
        $status = trim((string) $request->query('status', ''));
        $sorts = [
            'newest' => ['Últimos cadastrados', 'created_at', 'desc'],
            'oldest' => ['Primeiros cadastrados', 'created_at', 'asc'],
            'name_asc' => ['Nome: A–Z', 'name', 'asc'],
            'name_desc' => ['Nome: Z–A', 'name', 'desc'],
            'score_desc' => ['Nota geral: maior primeiro', 'overall_score', 'desc'],
            'score_asc' => ['Nota geral: menor primeiro', 'overall_score', 'asc'],
            'metascore_desc' => ['Metacritic (crítica): maior primeiro', 'metacritic_metascore', 'desc'],
            'metascore_asc' => ['Metacritic (crítica): menor primeiro', 'metacritic_metascore', 'asc'],
            'user_score_desc' => ['Metacritic (usuários): maior primeiro', 'metacritic_user_score', 'desc'],
            'user_score_asc' => ['Metacritic (usuários): menor primeiro', 'metacritic_user_score', 'asc'],
            'updated' => ['Atualizados recentemente', 'updated_at', 'desc'],
        ];
        $sort = $request->query('sort', 'newest');
        $sort = is_string($sort) && isset($sorts[$sort]) ? $sort : 'newest';
        [, $column, $direction] = $sorts[$sort];

        $query = Game::query()
            ->with(['studio:id,name'])
            ->withCount(['platforms', 'tags'])
            ->when($name !== '', function ($q) use ($name) {
                $q->where('name', 'like', "%{$name}%");
            })
            ->when(in_array($status, ['avaliacao', 'liberado', 'inativo'], true), function ($q) use ($status) {
                $q->where('status', $status);
            });

        // Coluna e direção vêm apenas da lista permitida; valores ausentes ficam no fim.
        $query->orderByRaw("CASE WHEN {$column} IS NULL THEN 1 ELSE 0 END")
            ->orderBy($column, $direction)
            ->orderBy('id', $direction);

        return [$query, ['name' => $name, 'status' => $status, 'sort' => $sort], $sorts];
    }

    /** Estúdios, plataformas e marcadores usados nos formulários de jogo. */
    public function formOptions(): array
    {
        return [
            'studios'   => Studio::query()->select(['id','name'])->orderBy('name')->get(),
            'platforms' => Platform::query()->select(['id','name'])->orderBy('name')->get(),
            'tags'      => Tag::query()->select(['id','name','slug'])->orderBy('name')->get(),
        ];
    }

    public function create(Request $request)
    {
        return Inertia::render('Admin/Games/Create', $this->formOptions() + [
            'duplicateGameUrl' => $request->session()->get('duplicate_game_url'),
        ]);
    }

    public function store(StoreGameRequest $request): RedirectResponse
    {
        $data = $request->validated();

        Log::info('ADMIN.GAMES.STORE.request', [
            'user_id' => auth()->id(),
            'keys' => array_keys($data),
            'name' => $data['name'] ?? null,
            'status' => $data['status'] ?? null,
        ]);

        
        return DB::transaction(function () use ($data, $request) {
            $status = $data['status'] ?? 'avaliacao';
            $releasedBy = $status === 'liberado' ? (auth()->id() ?: null) : null;

            $game = Game::withTrashed()->createOrFirst([
                'studio_id' => $data['studio_id'] ?? null,
                'name' => $data['name'],
            ], [
                'rawg_id' => $data['rawg_id'] ?? null,
                'cover_url' => $data['cover_url'] ?? null,
                'status' => $status,
                'released_by' => $releasedBy,
                'created_by' => auth()->id() ?: null,
                'age_rating' => $data['age_rating'] ?? null,
                'description' => $data['description'] ?? null,
                'metacritic_metascore' => $data['metacritic_metascore'] ?? null,
                'metacritic_user_score' => $data['metacritic_user_score'] ?? null,
                'overall_score' => $data['overall_score'] ?? null,
                'difficulty' => $data['difficulty'] ?? null,
                'gameplay_hours' => $data['gameplay_hours'] ?? null,
                'hours_to_finish' => $data['hours_to_finish'] ?? null,
                'ptbr_subtitled' => (bool) ($data['ptbr_subtitled'] ?? false),
                'ptbr_dubbed' => (bool) ($data['ptbr_dubbed'] ?? false),
            ]);

            if (! $game->wasRecentlyCreated) {
                if (! $game->trashed()) {
                    $route = $game->status === 'inativo' ? 'admin.games.edit' : 'games.show';
                    $request->session()->flash('duplicate_game_url', route($route, $game, absolute: false));
                }

                throw ValidationException::withMessages([
                    'name' => $game->trashed()
                        ? 'Este jogo já foi cadastrado para o estúdio selecionado, mas o cadastro foi excluído.'
                        : 'Este jogo já está cadastrado para o estúdio selecionado.',
                ])->redirectTo(route('admin.games.create'));
            }

            // Tags
            $game->tags()->sync($data['tag_ids'] ?? []);

            // Plataformas com data de lançamento no pivot
            $pivot = [];
            foreach (($data['platform_ids'] ?? []) as $pid) {
                $pivot[$pid] = [
                    'release_date' => $data['platform_releases'][$pid] ?? null,
                ];
            }
            if (!empty($pivot)) {
                $game->platforms()->sync($pivot);
            }

            // Imagens da galeria
            foreach (($data['gallery_urls'] ?? []) as $idx => $url) {
                GameImage::create([
                    'game_id' => $game->id,
                    'url' => $url,
                    'sort_order' => $idx,
                ]);
            }

            // Links externos
            foreach (($data['external_links'] ?? []) as $link) {
                GameLink::create([
                    'game_id' => $game->id,
                    'label' => $link['label'],
                    'url' => $link['url'],
                ]);
            }

            return redirect()->route('admin.games.edit', $game)->with('success', 'Jogo criado com sucesso.');
        });
    }

    /**
     * Captura e preenche dados de jogo via RAWG sem persistir.
     */
    public function capture(Request $request): JsonResponse
    {
        Log::info('ADMIN.GAMES.CAPTURE.request', [
            'user_id' => auth()->id(),
            'name' => $request->input('name'),
        ]);
        $data = $request->all();

        try {
            $apiKey = env('RAWG_API_KEY', '795dff3f70a64fc681e00517c530bf17');
            $name = (string) ($data['name'] ?? '');
            if ($apiKey && $name !== '') {
                $base = 'https://api.rawg.io/api/games';
                $resp = Http::timeout(8)->get($base, [ 'key' => $apiKey, 'search' => $name, 'search_exact' => true, 'page_size' => 1 ]);
                if (!$resp->ok() || empty($resp['results'])) {
                    $resp = Http::timeout(8)->get($base, [ 'key' => $apiKey, 'search' => $name, 'page_size' => 1 ]);
                }
                if ($resp->ok() && !empty($resp['results'])) {
                    $first = $resp['results'][0] ?? [];
                    if (empty($data['rawg_id'] ?? null) && !empty($first['id'])) {
                        $data['rawg_id'] = (int) $first['id'];
                    }
                    // Metascore e user score: só preencher se estiver vazio
                    if ((!isset($data['metacritic_metascore']) || $data['metacritic_metascore'] === null || $data['metacritic_metascore'] === '') && isset($first['metacritic']) && $first['metacritic'] !== null) {
                        $data['metacritic_metascore'] = (int) $first['metacritic'];
                    }
                    $rating = $first['rating'] ?? null;
                    if ((!isset($data['metacritic_user_score']) || $data['metacritic_user_score'] === null || $data['metacritic_user_score'] === '') && $rating !== null) {
                        $data['metacritic_user_score'] = round(((float) $rating) * 2, 2);
                    }
                    if (empty($data['cover_url'] ?? null)) {
                        $bg = $first['background_image'] ?? null;
                        if (is_string($bg) && $bg !== '') { $data['cover_url'] = $bg; }
                    }
                    $released = $first['released'] ?? null;
                    if ($released) {
                        $platformIds = (array) ($data['platform_ids'] ?? []);
                        if (!empty($platformIds)) {
                            $data['platform_releases'] = (array) ($data['platform_releases'] ?? []);
                            foreach ($platformIds as $pid) {
                                if (empty($data['platform_releases'][$pid] ?? null)) { $data['platform_releases'][$pid] = $released; }
                            }
                        }
                    }
                    $needsDescription = empty(trim((string) ($data['description'] ?? '')));
                    $needsStudio = empty($data['studio_id'] ?? null);
                    $needsTags = empty($data['tag_ids'] ?? []) || count((array) $data['tag_ids']) === 0;
                    $needsPlatforms = empty($data['platform_ids'] ?? []) || count((array) $data['platform_ids']) === 0;
                    if (($needsDescription || $needsStudio || $needsTags || $needsPlatforms) && !empty($first['id'])) {
                        $detail = Http::timeout(8)->get($base . '/' . $first['id'], [ 'key' => $apiKey ]);
                        if ($detail->ok()) {
                            $det = $detail->json();
                            if ($needsDescription) {
                                $desc = (string) ($det['description_raw'] ?? '');
                                if ($desc !== '') { $data['description'] = mb_substr($desc, 0, 10000); }
                            }
                            if ($needsStudio && !empty($det['developers']) && is_array($det['developers'])) {
                                $dev = $det['developers'][0] ?? null;
                                $devName = is_array($dev) ? ($dev['name'] ?? null) : null;
                                if (is_string($devName) && $devName !== '') {
                                    $studio = Studio::query()->whereRaw('LOWER(name) = ?', [mb_strtolower($devName)])->first();
                                    if (!$studio) { try { $studio = Studio::create(['name' => $devName]); } catch (\Throwable $e) { $studio = Studio::query()->where('name', $devName)->first(); } }
                                    if ($studio) { $data['studio_id'] = $studio->id; $data['studio_name'] = $studio->name; }
                                }
                            }
                            if ($needsTags) {
                                $ids = [];
                                $genres = is_array($det['genres'] ?? null) ? $det['genres'] : (is_array($first['genres'] ?? null) ? $first['genres'] : []);
                                foreach ($genres as $g) {
                                    $gname = is_array($g) ? ($g['name'] ?? null) : null;
                                    if (!is_string($gname) || $gname === '') continue;
                                    // Ignore numeric-only tags (e.g., "36")
                                    $trim = trim($gname);
                                    if ($trim !== '' && preg_match('/^\d+$/', $trim)) { continue; }
                                    $existing = Tag::query()->whereRaw('LOWER(name) = ?', [mb_strtolower($gname)])->first();
                                    if (!$existing) { $slug = Str::slug($gname); try { $existing = Tag::create(['name' => $gname, 'slug' => $slug]); } catch (\Throwable $e) { $existing = Tag::query()->where('slug', $slug)->first(); } }
                                    if ($existing) { $ids[] = $existing->id; }
                                }
                                if (!empty($ids)) { $data['tag_ids'] = array_values(array_unique($ids)); }
                            }
                            if ($needsPlatforms) {
                                $platIds = [];
                                $platReleases = (array) ($data['platform_releases'] ?? []);
                                $plats = is_array($det['platforms'] ?? null) ? $det['platforms'] : (is_array($first['platforms'] ?? null) ? $first['platforms'] : []);
                                foreach ($plats as $p) {
                                    $pname = null; if (is_array($p)) { $platObj = $p['platform'] ?? null; if (is_array($platObj)) { $pname = $platObj['name'] ?? null; } }
                                    if (!is_string($pname) || $pname === '') continue;
                                    // De-para de plataformas (normalização RAWG)
                                    $norm = mb_strtolower(trim($pname));
                                    if ($norm === 'genesis') { $pname = 'Mega Drive'; }
                                    elseif ($norm === 'nes') { $pname = 'Nintendo 8bits'; }
                                    elseif ($norm === 'snes') { $pname = 'Super Nintendo'; }
                                    $platform = Platform::query()->whereRaw('LOWER(name) = ?', [mb_strtolower($pname)])->first();
                                    if (!$platform) { try { $platform = Platform::create(['name' => $pname]); } catch (\Throwable $e) { $platform = Platform::query()->where('name', $pname)->first(); } }
                                    if ($platform) { $platIds[] = $platform->id; if (empty($platReleases[$platform->id] ?? null)) { $platReleased = $p['released_at'] ?? ($det['released'] ?? ($first['released'] ?? null)); if ($platReleased) { $platReleases[$platform->id] = $platReleased; } } }
                                }
                                if (!empty($platIds)) { $data['platform_ids'] = array_values(array_unique($platIds)); $data['platform_releases'] = $platReleases; }
                            }
                        }
                    }
                }
            }
        } catch (\Throwable $e) {
            // ignore enrichment errors
        }

        // Anexa metadados para o frontend atualizar combos imediatamente (sem refresh)
        try {
            // Studio name
            if (!empty($data['studio_id']) && empty($data['studio_name'] ?? null)) {
                $s = Studio::query()->select(['id','name'])->find($data['studio_id']);
                if ($s) { $data['studio_name'] = $s->name; }
            }

            // Tags meta
            $tagIds = array_values(array_unique((array) ($data['tag_ids'] ?? [])));
            if (!empty($tagIds)) {
                $tags = Tag::query()->whereIn('id', $tagIds)->select(['id','name','slug'])->orderBy('name')->get();
                $data['tags_meta'] = $tags->map(fn($t) => ['id' => $t->id, 'name' => $t->name, 'slug' => $t->slug])->values();
            }

            // Platforms meta
            $platIds = array_values(array_unique((array) ($data['platform_ids'] ?? [])));
            if (!empty($platIds)) {
                $plats = Platform::query()->whereIn('id', $platIds)->select(['id','name'])->orderBy('name')->get();
                $data['platforms_meta'] = $plats->map(fn($p) => ['id' => $p->id, 'name' => $p->name])->values();
            }
        } catch (\Throwable $e) {
            // Ignora falha ao montar metadados
        }

        return response()->json(['ok' => true, 'data' => $data]);
    }

    public function edit(Game $game)
    {
        return Inertia::render('Admin/Games/Edit', ['game' => $this->formPayload($game)] + $this->formOptions());
    }

    /** Dados de edição de um jogo, compartilhados pelo site e pelo app Android. */
    public function formPayload(Game $game): array
    {
        $game->load(['studio:id,name', 'tags:id', 'platforms:id', 'images:id,game_id,url,sort_order', 'links:id,game_id,label,url', 'releasedBy:id,name', 'createdBy:id,name']);

        return [
            'id' => $game->id,
            'rawg_id' => $game->rawg_id,
            'name' => $game->name,
            'studio_id' => $game->studio_id,
            'cover_url' => $game->cover_url,
            'age_rating' => $game->age_rating,
            'status' => $game->status,
            'released_by' => $game->released_by,
            'released_by_name' => optional($game->releasedBy)->name,
            'created_by' => $game->created_by,
            'created_by_name' => optional($game->createdBy)->name,
            'description' => $game->description,
            'metacritic_metascore' => $game->metacritic_metascore,
            'metacritic_user_score' => $game->metacritic_user_score,
            'overall_score' => $game->overall_score,
            'difficulty' => $game->difficulty,
            'gameplay_hours' => $game->gameplay_hours,
            'hours_to_finish' => $game->hours_to_finish,
            'ptbr_subtitled' => (bool) $game->ptbr_subtitled,
            'ptbr_dubbed' => (bool) $game->ptbr_dubbed,
            'tag_ids' => $game->tags->pluck('id'),
            'platform_ids' => $game->platforms->pluck('id'),
            'platform_releases' => $game->platforms->mapWithKeys(fn($p) => [$p->id => optional($p->pivot)->release_date])->all(),
            'gallery_urls' => $game->images->sortBy('sort_order')->pluck('url')->values(),
            'external_links' => $game->links->map(fn($l) => ['label' => $l->label, 'url' => $l->url])->values(),
        ];
    }

    /**
     * Captura e persiste informações de um jogo pelo ID do RAWG.
     * Não atualiza registros existentes; apenas cria se ainda não existir (por rawg_id ou por nome).
     */
    public function captureById(Request $request, Game $game): RedirectResponse
    {
        $rawgId = (int) $request->input('rawg_id');
        if ($rawgId <= 0) {
            return redirect()->back()->with('error', 'ID RAWG inválido.');
        }
        try {
            $res = app(RawgImporter::class)->upsertByRawgId($rawgId);
            if (($res['created'] ?? false) && !empty($res['game_id'])) {
                return redirect()->back()->with('success', 'Jogo importado com sucesso.');
            }
            return redirect()->back()->with('success', 'Nenhuma ação necessária (jogo já existente).');
        } catch (\Throwable $e) {
            Log::error('ADMIN.GAMES.captureById.error', [
                'rawg_id' => $rawgId,
                'message' => $e->getMessage(),
            ]);
            return redirect()->back()->with('error', 'Falha ao importar jogo pelo ID RAWG.');
        }
    }

    public function update(\App\Domain\Games\Http\Requests\StoreGameRequest $request, Game $game): RedirectResponse
    {
        $data = $request->validated();

        Log::info('ADMIN.GAMES.UPDATE.request', [
            'user_id' => auth()->id(),
            'game_id' => $game->id,
            'keys' => array_keys($data),
            'name' => $data['name'] ?? $game->name,
            'no_enrich' => (bool) $request->boolean('no_enrich'),
        ]);
        $notifyN8n = $request->boolean('from_capture');

        // Enriquecimento via RAWG na edição: se metascore não informado, tenta buscar
        try {
            $hasMeta = isset($data['metacritic_metascore']) && $data['metacritic_metascore'] !== null && $data['metacritic_metascore'] !== '';
            if ($request->boolean('no_enrich')) { $hasMeta = true; }
            if (!$hasMeta) {
                $apiKey = env('RAWG_API_KEY', '795dff3f70a64fc681e00517c530bf17');
                $name = (string) ($data['name'] ?? $game->name ?? '');
                if ($apiKey && $name !== '') {
                    $base = 'https://api.rawg.io/api/games';
                    $resp = Http::timeout(8)->get($base, [
                        'key' => $apiKey,
                        'search' => $name,
                        'search_exact' => true,
                        'page_size' => 1,
                    ]);
                    if (!$resp->ok() || empty($resp['results'])) {
                        $resp = Http::timeout(8)->get($base, [
                            'key' => $apiKey,
                            'search' => $name,
                            'page_size' => 1,
                        ]);
                    }
                    if ($resp->ok() && !empty($resp['results'])) {
                        $first = $resp['results'][0] ?? [];
                        if (isset($first['metacritic']) && $first['metacritic'] !== null) {
                            $data['metacritic_metascore'] = (int) $first['metacritic'];
                        }
                        $rating = $first['rating'] ?? null;
                        if ((!isset($data['metacritic_user_score']) || $data['metacritic_user_score'] === null || $data['metacritic_user_score'] === '') && $rating !== null) {
                            $score10 = round(((float) $rating) * 2, 2);
                            $data['metacritic_user_score'] = $score10;
                        }

                        // 1) Capa: se vazio, usa background_image
                        if (empty($data['cover_url'] ?? null)) {
                            $bg = $first['background_image'] ?? null;
                            if (is_string($bg) && $bg !== '') {
                                $data['cover_url'] = $bg;
                            }
                        }

                        // 2) Datas de lancamento por plataforma: preencher vazias com 'released' global
                        $released = $first['released'] ?? null; // YYYY-MM-DD
                        if ($released) {
                            $platformIds = (array) ($data['platform_ids'] ?? []);
                            if (!empty($platformIds)) {
                                $data['platform_releases'] = (array) ($data['platform_releases'] ?? []);
                                foreach ($platformIds as $pid) {
                                    if (empty($data['platform_releases'][$pid] ?? null)) {
                                        $data['platform_releases'][$pid] = $released;
                                    }
                                }
                            }
                        }

                        // 3) Se studio/tags/plataformas/descricao faltam, buscar detalhes do jogo
                        $needsDescription = empty(trim((string) ($data['description'] ?? '')));
                        $needsStudio = empty($data['studio_id'] ?? null);
                        $needsTags = empty($data['tag_ids'] ?? []) || count((array) $data['tag_ids']) === 0;
                        $needsPlatforms = empty($data['platform_ids'] ?? []) || count((array) $data['platform_ids']) === 0;

                        if (($needsDescription || $needsStudio || $needsTags || $needsPlatforms) && !empty($first['id'])) {
                            $detail = Http::timeout(8)->get($base . '/' . $first['id'], [ 'key' => $apiKey ]);
                            if ($detail->ok()) {
                                $det = $detail->json();

                                // Descricao (description_raw)
                                if ($needsDescription) {
                                    $desc = (string) ($det['description_raw'] ?? '');
                                    if ($desc !== '') {
                                        $data['description'] = mb_substr($desc, 0, 10000);
                                    }
                                }

                                // Studio (developers[0].name)
                                if ($needsStudio && !empty($det['developers']) && is_array($det['developers'])) {
                                    $dev = $det['developers'][0] ?? null;
                                    $devName = is_array($dev) ? ($dev['name'] ?? null) : null;
                                    if (is_string($devName) && $devName !== '') {
                                        $studio = Studio::query()
                                            ->whereRaw('LOWER(name) = ?', [mb_strtolower($devName)])
                                            ->first();
                                        if (!$studio) {
                                            try {
                                                $studio = Studio::create(['name' => $devName]);
                                            } catch (\Throwable $e) {
                                                $studio = Studio::query()->where('name', $devName)->first();
                                            }
                                        }
                                        if ($studio) {
                                            $data['studio_id'] = $studio->id;
                                            $data['studio_name'] = $studio->name;
                                        }
                                    }
                                }

                                // Tags (genres[].name)
                                if ($needsTags) {
                                    $ids = [];
                                    $genres = is_array($det['genres'] ?? null) ? $det['genres'] : (is_array($first['genres'] ?? null) ? $first['genres'] : []);
                                    foreach ($genres as $g) {
                                        $gname = is_array($g) ? ($g['name'] ?? null) : null;
                                        if (!is_string($gname) || $gname === '') continue;
                                        $t = trim($gname);
                                        if ($t !== '' && preg_match('/^\d+$/', $t)) continue;
                                        $existing = Tag::query()->whereRaw('LOWER(name) = ?', [mb_strtolower($gname)])->first();
                                        if (!$existing) {
                                            $slug = Str::slug($gname);
                                            try {
                                                $existing = Tag::create(['name' => $gname, 'slug' => $slug]);
                                            } catch (\Throwable $e) {
                                                $existing = Tag::query()->whereRaw('LOWER(name) = ?', [mb_strtolower($gname)])->orWhere('slug', $slug)->first();
                                            }
                                        }
                                        if ($existing) { $ids[] = $existing->id; }
                                    }
                                    if (!empty($ids)) {
                                        $data['tag_ids'] = array_values(array_unique($ids));
                                    }
                                }

                                // Plataformas (platforms[].platform.name) e datas se faltarem
                                if ($needsPlatforms) {
                                    $platIds = [];
                                    $platReleases = (array) ($data['platform_releases'] ?? []);
                                    $plats = is_array($det['platforms'] ?? null) ? $det['platforms'] : (is_array($first['platforms'] ?? null) ? $first['platforms'] : []);
                                    foreach ($plats as $p) {
                                        $pname = null;
                                        if (is_array($p)) {
                                            $platObj = $p['platform'] ?? null;
                                            if (is_array($platObj)) { $pname = $platObj['name'] ?? null; }
                                        }
                                    if (!is_string($pname) || $pname === '') continue;
                                    // Ignore numeric-only platform names
                                    $ptrim = trim($pname);
                                    if ($ptrim !== '' && preg_match('/^\d+$/', $ptrim)) { continue; }
                                    // De-para de plataformas (normalização RAWG)
                                    $norm = mb_strtolower($ptrim);
                                    if ($norm === 'genesis') { $pname = 'Mega Drive'; }
                                    elseif ($norm === 'nes') { $pname = 'Nintendo 8bits'; }
                                    elseif ($norm === 'snes') { $pname = 'Super Nintendo'; }
                                    $platform = Platform::query()->whereRaw('LOWER(name) = ?', [mb_strtolower($pname)])->first();
                                    if (!$platform) {
                                        try {
                                            $platform = Platform::create(['name' => $pname]);
                                        } catch (\Throwable $e) {
                                            $platform = Platform::query()->where('name', $pname)->first();
                                        }
                                    }
                                        if ($platform) {
                                            $platIds[] = $platform->id;
                                            if (empty($platReleases[$platform->id] ?? null)) {
                                                $platReleased = $p['released_at'] ?? ($det['released'] ?? $released ?? null);
                                                if ($platReleased) { $platReleases[$platform->id] = $platReleased; }
                                            }
                                        }
                                    }
                                    if (!empty($platIds)) {
                                        $data['platform_ids'] = array_values(array_unique($platIds));
                                        $data['platform_releases'] = $platReleases;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (\Throwable $e) {
            // ignora enriquecimento em caso de falha
        }

        $redirect = DB::transaction(function () use ($data, $game) {
            $newStatus = $data['status'] ?? $game->status;
            $releasedBy = $game->released_by;
            if ($game->status !== 'liberado' && $newStatus === 'liberado') {
                $releasedBy = auth()->id() ?: $releasedBy; // registra quem liberou
            }

            $game->update([
                'rawg_id' => $data['rawg_id'] ?? null,
                'studio_id' => $data['studio_id'] ?? null,
                'name' => $data['name'],
                'cover_url' => $data['cover_url'] ?? null,
                'status' => $newStatus,
                'released_by' => $releasedBy,
                'age_rating' => $data['age_rating'] ?? null,
                'description' => $data['description'] ?? null,
                'metacritic_metascore' => $data['metacritic_metascore'] ?? null,
                'metacritic_user_score' => $data['metacritic_user_score'] ?? null,
                'overall_score' => $data['overall_score'] ?? null,
                'difficulty' => $data['difficulty'] ?? null,
                'gameplay_hours' => $data['gameplay_hours'] ?? null,
                'hours_to_finish' => $data['hours_to_finish'] ?? null,
                'ptbr_subtitled' => (bool) ($data['ptbr_subtitled'] ?? false),
                'ptbr_dubbed' => (bool) ($data['ptbr_dubbed'] ?? false),
            ]);

            // Tags
            $game->tags()->sync($data['tag_ids'] ?? []);

            // Plataformas + datas
            $pivot = [];
            foreach (($data['platform_ids'] ?? []) as $pid) {
                $pivot[$pid] = [
                    'release_date' => $data['platform_releases'][$pid] ?? null,
                ];
            }
            $game->platforms()->sync($pivot);

            // Imagens (recria)
            $game->images()->delete();
            foreach (($data['gallery_urls'] ?? []) as $idx => $url) {
                GameImage::create([
                    'game_id' => $game->id,
                    'url' => $url,
                    'sort_order' => $idx,
                ]);
            }

            // Links (recria)
            $game->links()->delete();
            foreach (($data['external_links'] ?? []) as $link) {
                GameLink::create([
                    'game_id' => $game->id,
                    'label' => $link['label'],
                    'url' => $link['url'],
                ]);
            }

            return redirect()->route('admin.games.edit', $game)->with('success', 'Jogo atualizado com sucesso.');
        });

        if ($notifyN8n) {
            $game->refresh();
            app(N8nWebhookNotifier::class)->notify($game);
        }

        return $redirect;
    }

    public function notifyN8n(Game $game): JsonResponse
    {
        if (trim((string) $game->name) === '') {
            return response()->json(['message' => 'Nome do jogo obrigatorio.'], 422);
        }
        if (!$game->platforms()->exists()) {
            return response()->json(['message' => 'Informe ao menos uma plataforma.'], 422);
        }

        app(N8nWebhookNotifier::class)->notify($game);

        return response()->json(['ok' => true]);
    }

    public function destroy(Game $game): RedirectResponse
    {
        DB::transaction(function () use ($game) {
            $game->tags()->detach();
            $game->platforms()->detach();
            $game->images()->delete();
            $game->links()->delete();
            $game->delete(); // Soft delete
        });

        return redirect()->route('admin.games.index')->with('success', 'Jogo removido com sucesso.');
    }

    /**
     * Remove uma imagem específica da galeria (admin/moderador).
     */
    public function removeImage(Request $request, Game $game, GameImage $image): JsonResponse
    {
        if ((int) $image->game_id !== (int) $game->id) {
            return response()->json(['ok' => false, 'message' => 'Imagem não pertence ao jogo.'], 422);
        }
        try {
            $image->delete();
        } catch (\Throwable $e) {
            return response()->json(['ok' => false], 500);
        }
        return response()->json(['ok' => true]);
    }
    
    // (Removido) suporte a tradução automática
}
