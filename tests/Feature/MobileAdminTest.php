<?php

namespace Tests\Feature;

use App\Domain\Auth\Services\MobileSessions;
use App\Models\Game;
use App\Models\Platform;
use App\Models\Studio;
use App\Models\Tag;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Http;
use Tests\TestCase;

class MobileAdminTest extends TestCase
{
    use RefreshDatabase;

    private const BASE = '/api/mobile/v1/conta/admin';

    public function test_common_users_cannot_open_the_native_admin(): void
    {
        $this->withToken($this->tokenFor(User::factory()->create(['role' => 'co.mum'])));

        $this->getJson(self::BASE)->assertForbidden();
        $this->postJson(self::BASE.'/jogos', ['name' => 'Bloqueado'])->assertForbidden();
        $this->assertDatabaseMissing('games', ['name' => 'Bloqueado']);
    }

    public function test_admin_manages_games_through_the_site_rules(): void
    {
        Http::fake();
        $admin = User::factory()->create(['role' => 'admin']);
        $studio = Studio::create(['name' => 'Estúdio Nativo']);
        $platform = Platform::create(['name' => 'Switch']);
        $tag = Tag::create(['name' => 'Aventura', 'slug' => 'aventura']);
        $this->withToken($this->tokenFor($admin));

        $this->getJson('/api/mobile/v1/conta')->assertOk()->assertJsonPath('user.role', 'admin');
        $this->getJson(self::BASE.'/jogos/opcoes')->assertOk()
            ->assertJsonPath('studios.0.name', 'Estúdio Nativo')
            ->assertJsonPath('platforms.0.id', $platform->id);

        $payload = [
            'name' => 'Jogo do App',
            'studio_id' => $studio->id,
            'status' => 'liberado',
            'tag_ids' => [$tag->id],
            'platform_ids' => [$platform->id],
            'platform_releases' => [(string) $platform->id => '2024-05-01'],
            'external_links' => [['label' => 'Loja', 'url' => 'https://example.com/loja']],
            'ptbr_subtitled' => true,
            'no_enrich' => true,
        ];
        $id = $this->postJson(self::BASE.'/jogos', $payload)->assertOk()
            ->assertJsonPath('ok', true)->json('id');
        $this->assertIsInt($id);

        $this->postJson(self::BASE.'/jogos', $payload)->assertStatus(422)
            ->assertJsonValidationErrors('name');
        $this->postJson(self::BASE.'/jogos', ['name' => ''])->assertStatus(422)
            ->assertJsonValidationErrors('name');

        $this->getJson(self::BASE."/jogos/$id")->assertOk()
            ->assertJsonPath('game.name', 'Jogo do App')
            ->assertJsonPath('game.platform_releases.'.$platform->id, '2024-05-01')
            ->assertJsonPath('game.external_links.0.label', 'Loja');
        $this->getJson(self::BASE.'/jogos?name=App&status=liberado')->assertOk()
            ->assertJsonPath('games.data.0.id', $id)
            ->assertJsonPath('games.data.0.studio', 'Estúdio Nativo');

        $this->putJson(self::BASE."/jogos/$id", ['name' => 'Jogo Editado', 'status' => 'inativo'] + $payload)
            ->assertOk()->assertJsonPath('id', $id);
        $this->assertDatabaseHas('games', ['id' => $id, 'name' => 'Jogo Editado', 'status' => 'inativo']);
        $this->getJson(self::BASE)->assertOk()->assertJsonPath('games.inativo', 1);

        $this->deleteJson(self::BASE."/jogos/$id")->assertOk()->assertJsonPath('ok', true);
        $this->assertSoftDeleted('games', ['id' => $id]);
    }

    public function test_moderator_reviews_requests_and_users(): void
    {
        $moderator = User::factory()->create(['role' => 'moderador']);
        $author = User::factory()->create(['role' => 'co.mum']);
        $admin = User::factory()->create(['role' => 'admin']);
        $studio = Studio::create(['name' => 'Estúdio Pedido']);
        $pending = Game::create(['name' => 'Pedido', 'studio_id' => $studio->id, 'status' => 'avaliacao', 'created_by' => $author->id]);
        $released = Game::create(['name' => 'Pronto', 'studio_id' => $studio->id, 'status' => 'liberado']);
        $this->withToken($this->tokenFor($moderator));

        $this->getJson(self::BASE.'/solicitacoes')->assertOk()
            ->assertJsonCount(1, 'requests')
            ->assertJsonPath('requests.0.created_by', $author->name);
        $this->putJson(self::BASE."/solicitacoes/{$pending->id}/liberar")->assertOk();
        $this->assertDatabaseHas('games', ['id' => $pending->id, 'status' => 'liberado', 'released_by' => $moderator->id]);
        $this->putJson(self::BASE."/solicitacoes/{$released->id}/liberar")->assertStatus(422)
            ->assertJsonPath('message', 'Este jogo não está em avaliação.');

        $this->getJson(self::BASE.'/usuarios?q='.urlencode($author->email))->assertOk()
            ->assertJsonPath('users.data.0.id', $author->id);
        $this->getJson(self::BASE."/usuarios/{$author->id}")->assertOk()
            ->assertJsonPath('abilities.canBlock', true)
            ->assertJsonPath('allowedRoles', ['co.mum', 'moderador']);
        $this->putJson(self::BASE."/usuarios/{$author->id}/bloquear")->assertOk();
        $this->assertTrue($author->fresh()->is_blocked);
        $this->putJson(self::BASE."/usuarios/{$admin->id}/bloquear")->assertStatus(422);
        $this->putJson(self::BASE."/usuarios/{$author->id}", ['name' => 'Novo Nome', 'role' => 'admin'])
            ->assertStatus(422)->assertJsonValidationErrors('role');
        $this->putJson(self::BASE."/usuarios/{$author->id}", ['name' => 'Novo Nome', 'role' => 'moderador'])
            ->assertOk();
        $this->assertDatabaseHas('users', ['id' => $author->id, 'name' => 'Novo Nome', 'role' => 'moderador']);
    }

    private function tokenFor(User $user): string
    {
        $verifier = str_repeat('v', 43);
        $challenge = rtrim(strtr(base64_encode(hash('sha256', $verifier, true)), '+/', '-_'), '=');
        $sessions = app(MobileSessions::class);

        return $sessions->exchange($sessions->authorize($user, $challenge), $verifier);
    }
}
