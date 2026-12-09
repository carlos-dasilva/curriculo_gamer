<?php

namespace App\Domain\Games\Http\Controllers\Api;

use App\Domain\Games\Http\Controllers\GameController;
use App\Domain\Users\Http\Controllers\UserManagementController;
use App\Models\Game;
use App\Models\User;
use Illuminate\Http\Request;

/** Leituras do painel administrativo usadas pelas telas nativas do app Android. */
class MobileAdminController
{
    public function summary(Request $request): array
    {
        $games = Game::query()->selectRaw('status, COUNT(*) as total')->groupBy('status')
            ->pluck('total', 'status');

        return [
            'role' => self::role($request->user()),
            'games' => [
                'total' => (int) $games->sum(),
                'liberado' => (int) ($games['liberado'] ?? 0),
                'avaliacao' => (int) ($games['avaliacao'] ?? 0),
                'inativo' => (int) ($games['inativo'] ?? 0),
            ],
            'users' => [
                'total' => User::query()->count(),
                'blocked' => User::query()->where('is_blocked', true)->count(),
            ],
        ];
    }

    public function games(Request $request, GameController $games): array
    {
        [$query, $filters, $sorts] = $games->adminListing($request);

        return [
            'filters' => $filters,
            'sorts' => collect($sorts)->map(fn ($option, $value) => ['value' => $value, 'label' => $option[0]])->values(),
            'games' => $query->paginate(20)->through(fn (Game $game) => [
                'id' => $game->id,
                'name' => $game->name,
                'status' => $game->status,
                'cover_url' => $game->cover_url,
                'studio' => $game->studio?->name,
                'platforms_count' => (int) $game->platforms_count,
                'tags_count' => (int) $game->tags_count,
                'overall_score' => $game->overall_score,
                'metacritic_metascore' => $game->metacritic_metascore,
            ]),
        ];
    }

    public function options(GameController $games): array
    {
        return $games->formOptions();
    }

    public function game(Game $game, GameController $games): array
    {
        return ['game' => $games->formPayload($game)];
    }

    public function requests(): array
    {
        return [
            'requests' => Game::query()
                ->with(['studio:id,name', 'createdBy:id,name'])
                ->where('status', 'avaliacao')
                ->latest()
                ->limit(200)
                ->get()
                ->map(fn (Game $game) => [
                    'id' => $game->id,
                    'name' => $game->name,
                    'cover_url' => $game->cover_url,
                    'studio' => $game->studio?->name,
                    'created_by' => $game->createdBy?->name,
                    'created_at' => $game->created_at?->toIso8601String(),
                ]),
        ];
    }

    public function users(Request $request): array
    {
        $filters = $request->validate([
            'q' => ['nullable', 'string', 'max:150'],
            'role' => ['nullable', 'in:co.mum,moderador,admin'],
        ]);
        $search = trim((string) ($filters['q'] ?? ''));

        return [
            'users' => User::query()
                ->select(['id', 'name', 'email', 'role', 'avatar_url', 'is_blocked'])
                ->when($search !== '', fn ($query) => $query->where(fn ($match) => $match
                    ->where('name', 'like', "%{$search}%")
                    ->orWhere('email', 'like', "%{$search}%")))
                ->when($filters['role'] ?? null, fn ($query, $role) => $query->where('role', $role))
                ->orderBy('name')
                ->paginate(30)
                ->through(fn (User $user) => [
                    'id' => $user->id,
                    'name' => $user->name,
                    'email' => $user->email,
                    'avatar_url' => $user->avatar_url,
                    'role' => self::role($user),
                    'is_blocked' => (bool) $user->is_blocked,
                ]),
        ];
    }

    public function user(User $user, UserManagementController $users): array
    {
        return $users->editorData($user);
    }

    public static function role(?User $user): string
    {
        $role = $user?->role;

        return strtolower(trim((string) (is_object($role) ? $role->value : ($role ?? 'co.mum'))));
    }
}
