<?php

namespace Tests\Feature;

use App\Models\Game;
use App\Models\Platform;
use App\Models\Studio;
use App\Models\Tag;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Inertia\Testing\AssertableInertia;
use Tests\TestCase;

class MobileCatalogTest extends TestCase
{
    use RefreshDatabase;

    public function test_guest_can_open_app_without_preloading_the_catalog(): void
    {
        $this->get('/?origem=android')->assertRedirect(route('mobile.home'));

        $this->get('/app?q=Zelda&sub=1')
            ->assertOk()
            ->assertInertia(fn (AssertableInertia $page) => $page
                ->component('Home/Index', false)
                ->where('mobile', true)
                ->where('filters.q', 'Zelda')
                ->where('filters.sub', true)
                ->missing('games')
            );
    }

    public function test_mobile_catalog_matches_the_website_and_exposes_only_released_games(): void
    {
        $studio = Studio::create(['name' => 'Studio Lua']);
        $platform = Platform::create(['name' => 'Console Lua']);
        $tag = Tag::create(['name' => 'Aventura', 'slug' => 'aventura-lua']);

        $game = Game::create([
            'name' => 'Jogo principal',
            'studio_id' => $studio->id,
            'status' => 'liberado',
            'ptbr_subtitled' => true,
            'ptbr_dubbed' => true,
        ]);
        $game->platforms()->attach($platform);
        $game->tags()->attach($tag);
        $localized = ['studio_id' => $studio->id, 'ptbr_subtitled' => true, 'ptbr_dubbed' => true];
        Game::create(['name' => 'Lua sem dublagem', 'status' => 'liberado', 'ptbr_dubbed' => false] + $localized);
        Game::create(['name' => 'Lua em avaliação', 'status' => 'avaliacao'] + $localized);
        Game::create(['name' => 'Lua removida', 'status' => 'liberado'] + $localized)->delete();

        $query = 'q=lua&sub=1&dub=1';
        $this->get('/?'.$query)
            ->assertInertia(fn (AssertableInertia $page) => $page
                ->has('games.data', 1)
                ->where('games.data.0.id', $game->id)
            );

        $this->getJson('/api/mobile/v1/catalogo?'.$query)
            ->assertOk()
            ->assertJsonPath('total', 1)
            ->assertJsonPath('data.0.id', $game->id)
            ->assertJsonPath('data.0.studio.name', 'Studio Lua')
            ->assertJsonPath('data.0.platforms.0', ['name' => 'Console Lua'])
            ->assertJsonPath('data.0.tags.0', ['name' => 'Aventura', 'slug' => 'aventura-lua'])
            ->assertJsonMissingPath('data.0.created_by');
    }

    public function test_mobile_catalog_paginates_and_returns_json_for_invalid_filters(): void
    {
        $studio = Studio::create(['name' => 'Studio dos jogos']);
        foreach (range(1, 31) as $number) {
            Game::create(['name' => sprintf('Jogo %02d', $number), 'status' => 'liberado', 'studio_id' => $studio->id]);
        }

        $this->getJson('/api/mobile/v1/catalogo?q=Jogo&page=2')
            ->assertOk()
            ->assertJsonPath('current_page', 2)
            ->assertJsonPath('per_page', 30)
            ->assertJsonPath('total', 31)
            ->assertJsonPath('data.0.name', 'Jogo 31');

        $this->get('/api/mobile/v1/catalogo?q[]=Lua&page=0&dub=2')
            ->assertUnprocessable()
            ->assertJsonValidationErrors(['q', 'page', 'dub']);
    }
}
