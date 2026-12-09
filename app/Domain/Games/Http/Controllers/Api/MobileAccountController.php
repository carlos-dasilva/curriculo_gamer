<?php

namespace App\Domain\Games\Http\Controllers\Api;

use App\Domain\Collection\Services\CollectionQuery;
use App\Domain\Games\Http\Controllers\GameProgressController;
use App\Domain\Games\Http\Controllers\UserGameInfoController;
use App\Models\Game;
use App\Models\Platform;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class MobileAccountController
{
    public function profile(Request $request): array
    {
        return ['user' => $request->user()->only(['id', 'name', 'email', 'avatar_url']) + [
            'role' => MobileAdminController::role($request->user()),
        ]];
    }

    public function collection(Request $request, string $kind, CollectionQuery $collections): array
    {
        $filters = $request->validate(['q' => ['nullable', 'string', 'max:150']]);
        $query = $collections->query($kind, $request->user()->id, $filters)
            ->with($collections->relations($kind));

        return [
            'items' => $collections->ordered($query, $kind, 'newest')->paginate(24)
                ->through(fn ($item) => $collections->present($item, $kind)),
        ];
    }

    public function progress(Request $request, Game $game, Platform $platform, GameProgressController $progress): JsonResponse
    {
        abort_unless($game->status === 'liberado', 404);

        return $progress->update($request, $game, $platform);
    }

    public function saveGameInfo(Request $request, Game $game, UserGameInfoController $gameInfo): JsonResponse
    {
        abort_unless($game->status === 'liberado', 404);

        return $gameInfo->save($request, $game);
    }
}
