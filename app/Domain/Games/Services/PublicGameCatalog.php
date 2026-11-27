<?php

namespace App\Domain\Games\Services;

use App\Models\Game;
use Illuminate\Http\Request;
use Illuminate\Pagination\LengthAwarePaginator;

class PublicGameCatalog
{
    public function filters(Request $request): array
    {
        $query = $request->query('q');

        return [
            'q' => is_string($query) ? trim($query) : '',
            'sub' => $request->boolean('sub'),
            'dub' => $request->boolean('dub'),
        ];
    }

    public function paginate(array $filters): LengthAwarePaginator
    {
        return Game::query()
            ->select([
                'id', 'studio_id', 'name', 'cover_url', 'description', 'overall_score',
                'metacritic_metascore', 'metacritic_user_score', 'ptbr_subtitled', 'ptbr_dubbed', 'created_at',
            ])
            ->where('status', 'liberado')
            ->with(['studio:id,name', 'platforms:id,name', 'tags:id,name,slug'])
            ->when($filters['q'] !== '', function ($query) use ($filters) {
                $like = '%'.$filters['q'].'%';

                $query->where(function ($matches) use ($like) {
                    $matches->where('name', 'like', $like)
                        ->orWhereHas('studio', fn ($studio) => $studio->where('name', 'like', $like))
                        ->orWhereHas('platforms', fn ($platform) => $platform->where('name', 'like', $like))
                        ->orWhereHas('tags', fn ($tag) => $tag->where('name', 'like', $like)->orWhere('slug', 'like', $like));
                });
            })
            ->when($filters['sub'], fn ($query) => $query->where('ptbr_subtitled', true))
            ->when($filters['dub'], fn ($query) => $query->where('ptbr_dubbed', true))
            ->orderByDesc('overall_score')
            ->orderByDesc('metacritic_metascore')
            ->orderByDesc('metacritic_user_score')
            ->orderByDesc('created_at')
            ->orderBy('name')
            ->orderBy('id')
            ->paginate(30);
    }
}
