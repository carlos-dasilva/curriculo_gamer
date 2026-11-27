<?php

namespace App\Domain\Games\Http\Controllers\Api;

use App\Domain\Games\Services\PublicGameCatalog;
use App\Models\Game;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class MobileCatalogController
{
    public function __invoke(Request $request, PublicGameCatalog $catalog): JsonResponse
    {
        $request->validate([
            'q' => ['nullable', 'string', 'max:200'],
            'sub' => ['sometimes', 'boolean'],
            'dub' => ['sometimes', 'boolean'],
            'page' => ['sometimes', 'integer', 'min:1'],
        ]);

        $filters = $catalog->filters($request);
        $games = $catalog->paginate($filters)
            ->appends($request->only('q', 'sub', 'dub'))
            ->through(fn (Game $game) => [
                'id' => $game->id,
                'name' => $game->name,
                'cover_url' => $game->cover_url,
                'description' => $game->description,
                'overall_score' => $game->overall_score,
                'ptbr_subtitled' => (bool) $game->ptbr_subtitled,
                'ptbr_dubbed' => (bool) $game->ptbr_dubbed,
                'studio' => $game->studio?->only('name'),
                'platforms' => $game->platforms->map->only('name'),
                'tags' => $game->tags->map->only(['name', 'slug']),
            ]);

        return response()->json($games);
    }
}
