<?php

namespace Tests\Feature;

use App\Domain\Auth\Services\MobileSessions;
use App\Models\Game;
use App\Models\Platform;
use App\Models\Studio;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class MobileAccountTest extends TestCase
{
    use RefreshDatabase;

    public function test_mobile_login_requires_pkce_and_consumes_the_authorization_code(): void
    {
        $user = User::factory()->create();
        $verifier = str_repeat('a', 43);

        $this->getJson('/api/mobile/v1/conta')->assertUnauthorized();
        $approval = $this->actingAs($user)->post('/app/android/autorizar', [
            'client' => 'br.com.curriculogamer.app',
            'state' => str_repeat('s', 43),
            'challenge' => $this->challenge($verifier),
        ])->assertOk()->assertSee('br.com.curriculogamer.app://oauth?', false);
        preg_match('/code=([A-Za-z0-9_-]{43})/', $approval->getContent(), $match);
        $this->assertNotEmpty($match[1] ?? null);
        $code = $match[1];

        $this->postJson('/api/mobile/v1/sessao', [
            'code' => $code, 'verifier' => str_repeat('b', 43),
        ])->assertUnauthorized();
        $token = $this->postJson('/api/mobile/v1/sessao', compact('code', 'verifier'))
            ->assertOk()->json('token');
        $this->postJson('/api/mobile/v1/sessao', compact('code', 'verifier'))->assertUnauthorized();

        $this->withToken($token)->getJson('/api/mobile/v1/conta')
            ->assertOk()
            ->assertJsonPath('user.id', $user->id)
            ->assertJsonMissingPath('user.password');
        $this->deleteJson('/api/mobile/v1/conta/sessao')->assertOk();
        $this->getJson('/api/mobile/v1/conta')->assertUnauthorized();
    }

    public function test_native_game_progress_and_backlog_share_the_existing_user_data(): void
    {
        $user = User::factory()->create();
        $studio = Studio::create(['name' => 'Studio Android']);
        $platform = Platform::create(['name' => 'Switch']);
        $game = Game::create(['name' => 'Aventura', 'studio_id' => $studio->id, 'status' => 'liberado']);
        $game->platforms()->attach($platform);

        $verifier = str_repeat('x', 43);
        $sessions = app(MobileSessions::class);
        $token = $sessions->exchange($sessions->authorize($user, $this->challenge($verifier)), $verifier);
        $this->assertNotNull($token);
        $this->withToken($token);
        $base = '/api/mobile/v1/conta';
        $path = "$base/jogos/{$game->id}";

        $this->postJson("$path/backlog")->assertOk();
        $this->getJson("$base/backlog")->assertOk()->assertJsonPath('items.0.game.id', $game->id);
        $this->postJson("$path/plataformas/{$platform->id}/status", ['status' => 'finalizei'])
            ->assertOk()->assertJsonPath('backlog_removed', true);
        $this->getJson($path)->assertOk()
            ->assertJsonPath('game.name', 'Aventura')
            ->assertJsonPath('myPlatformStatuses.'.$platform->id, 'finalizei')
            ->assertJsonPath('isBacklogged', false);

        $this->getJson("$base/curriculo?status=finalizei")->assertOk()
            ->assertJsonPath('summary.finalizei', 1)
            ->assertJsonPath('games.data.0.id', $game->id);
        $this->getJson("$base/colecao/jogos")->assertOk()->assertJsonCount(0, 'items.data');
        $user->forceFill(['is_blocked' => true])->save();
        $this->getJson("$base/backlog")->assertUnauthorized();
    }

    private function challenge(string $verifier): string
    {
        return rtrim(strtr(base64_encode(hash('sha256', $verifier, true)), '+/', '-_'), '=');
    }
}
