<?php

use Illuminate\Support\Facades\Route;
use Illuminate\Support\Facades\Auth;
use App\Domain\Home\Http\Controllers\HomeController;
use App\Domain\Auth\Http\Controllers\GoogleAuthController;
use App\Domain\Auth\Http\Controllers\MobileLoginController;
use App\Domain\Profile\Http\Controllers\ProfileController;
use App\Domain\Users\Http\Controllers\UserManagementController;
use App\Domain\Dashboard\Http\Controllers\DashboardController;
use App\Domain\Diagnostics\Http\Controllers\DiagnosticsController;
use App\Domain\Settings\Http\Controllers\ConfigController;
use App\Domain\Legal\Http\Controllers\PrivacyController;
use App\Domain\Legal\Http\Controllers\TermsController;
use App\Domain\Studios\Http\Controllers\StudioController;
use App\Domain\Platforms\Http\Controllers\PlatformController;
use App\Domain\Tags\Http\Controllers\TagController;
use App\Domain\Games\Http\Controllers\GameController as GamesController;
use App\Domain\Games\Http\Controllers\PublicGameController;
use App\Domain\Games\Http\Controllers\GameCommentsController;
use App\Domain\Games\Http\Controllers\UserGameInfoController;
use App\Domain\Games\Http\Controllers\GameProgressController;
use App\Domain\Games\Http\Controllers\CurriculumController;
use App\Domain\Games\Http\Controllers\BacklogController;
use App\Domain\Users\Http\Controllers\FollowController;
use App\Domain\Profile\Http\Controllers\OptionsController;
use App\Domain\Chronologies\Http\Controllers\ChronologyController;
use App\Domain\Collection\Http\Controllers\CollectionCatalogController;
use App\Domain\Collection\Http\Controllers\CollectionController;

Route::middleware('cache.headers:private;no_store')->prefix('colecao/{user}')->whereNumber('user')->name('collection.public.')->group(function () {
    Route::get('/', [CollectionController::class, 'publicDashboard'])->name('dashboard');
    Route::get('/a-venda', [CollectionController::class, 'publicSales'])->name('sales');
    Route::get('/{kind}', [CollectionController::class, 'publicIndex'])->whereIn('kind', ['consoles', 'jogos', 'acessorios'])->name('index');
    Route::get('/{kind}/{item}', [CollectionController::class, 'publicShow'])->whereIn('kind', ['consoles', 'jogos', 'acessorios'])->whereNumber('item')->name('show');
});

Route::middleware(['auth', 'cache.headers:private;no_store'])->prefix('minha-colecao')->name('collection.')->group(function () {
    Route::get('/', [CollectionController::class, 'dashboard'])->name('dashboard');
    Route::get('/a-venda', [CollectionController::class, 'sales'])->name('sales');
    Route::get('/buscar/{source}', [CollectionController::class, 'lookup'])->name('lookup');
    Route::get('/{kind}', [CollectionController::class, 'index'])->whereIn('kind', ['consoles', 'jogos', 'acessorios'])->name('index');
    Route::get('/{kind}/novo', [CollectionController::class, 'create'])->whereIn('kind', ['consoles', 'jogos', 'acessorios'])->name('create');
    Route::post('/{kind}', [CollectionController::class, 'store'])->whereIn('kind', ['consoles', 'jogos', 'acessorios'])->name('store');
    Route::get('/{kind}/{item}/exportar', [CollectionController::class, 'export'])->whereIn('kind', ['consoles', 'jogos', 'acessorios'])->whereNumber('item')->name('export');
    Route::get('/{kind}/{item}/editar', [CollectionController::class, 'edit'])->whereIn('kind', ['consoles', 'jogos', 'acessorios'])->whereNumber('item')->name('edit');
    Route::get('/{kind}/{item}', [CollectionController::class, 'show'])->whereIn('kind', ['consoles', 'jogos', 'acessorios'])->whereNumber('item')->name('show');
    Route::put('/{kind}/{item}', [CollectionController::class, 'update'])->whereIn('kind', ['consoles', 'jogos', 'acessorios'])->whereNumber('item')->name('update');
    Route::delete('/{kind}/{item}', [CollectionController::class, 'destroy'])->whereIn('kind', ['consoles', 'jogos', 'acessorios'])->whereNumber('item')->name('destroy');
});

Route::middleware(['auth', 'role:admin'])->prefix('admin/colecao')->name('admin.collection.')->group(function () {
    Route::get('/', [CollectionCatalogController::class, 'index'])->name('index');
    Route::get('/plataformas', [CollectionCatalogController::class, 'platforms'])->name('platforms');
    Route::put('/plataformas/{platform}', [CollectionCatalogController::class, 'mapPlatform'])->name('platforms.update');
    Route::get('/cadastros/{catalog}', [CollectionCatalogController::class, 'index'])->name('catalogs.index');
    Route::post('/cadastros/{catalog}', [CollectionCatalogController::class, 'store'])->name('catalogs.store');
    Route::put('/cadastros/{catalog}/{entry}', [CollectionCatalogController::class, 'update'])->whereNumber('entry')->name('catalogs.update');
});

// Rota Home (Inertia)
Route::get('/', [HomeController::class, 'index'])->name('home');
Route::get('/app', [HomeController::class, 'mobile'])->name('mobile.home');
Route::get('/app/android/baixar', \App\Domain\Home\Http\Controllers\AndroidDownloadController::class)->name('mobile.android.download');

// Política de Privacidade (pública)
Route::get('/politica-privacidade', [PrivacyController::class, 'index'])->name('privacy');

// Termos de Uso (pública)
Route::get('/termos-uso', [TermsController::class, 'index'])->name('terms');

// Página de jogo (restrita a usuários autenticados)
Route::middleware('auth')->get('/jogos/{game}', [PublicGameController::class, 'show'])->name('games.show');
Route::middleware('auth')->post('/jogos/{game}/minhas-informacoes', [UserGameInfoController::class, 'save'])->name('games.mine.save');
Route::middleware('auth')->post('/jogos/{game}/backlog', [BacklogController::class, 'store'])->name('games.backlog.store');
Route::middleware('auth')->delete('/jogos/{game}/backlog', [BacklogController::class, 'destroy'])->name('games.backlog.destroy');
Route::middleware('auth')->post('/jogos/{game}/plataformas/{platform}/status', [GameProgressController::class, 'update'])->name('games.platform.status');
// Comentários da Comunidade (público para listar; ações autenticadas)
Route::get('/jogos/{game}/comentarios', [GameCommentsController::class, 'index'])->name('games.comments.index');
Route::middleware('auth')->post('/jogos/{game}/comentarios/{commentUser}/nota', [GameCommentsController::class, 'rate'])->name('games.comments.rate');
Route::middleware(['auth','role:moderador,admin'])->delete('/jogos/{game}/comentarios/{commentUser}', [GameCommentsController::class, 'destroy'])->name('games.comments.destroy');

// Autenticação Google OAuth2 (Socialite)
Route::get('/auth/redirect/google', [GoogleAuthController::class, 'redirect'])->name('auth.google.redirect');
Route::get('/auth/callback/google', [GoogleAuthController::class, 'callback'])->name('auth.google.callback');

Route::middleware(['auth', 'throttle:12,1'])->group(function () {
    Route::get('/app/android/autorizar', [MobileLoginController::class, 'confirm'])->name('mobile.android.confirm');
    Route::post('/app/android/autorizar', [MobileLoginController::class, 'authorize'])->name('mobile.android.authorize');
});

// Logout via POST para evitar CSRF via GET
Route::post('/logout', function () {
    Auth::logout();
    request()->session()->invalidate();
    request()->session()->regenerateToken();
    return redirect()->route('home');
})->name('logout');

// Perfil do usuário (somente autenticado)
Route::middleware('auth')->group(function () {
    Route::get('/perfil', [ProfileController::class, 'index'])->name('profile.index');
    Route::put('/perfil', [ProfileController::class, 'update'])->name('profile.update');
});

// Seguir/Deixar de seguir usuários (somente autenticado)
Route::middleware('auth')->group(function () {
    Route::post('/usuarios/{user}/seguir', [FollowController::class, 'follow'])->whereNumber('user')->name('users.follow');
    Route::delete('/usuarios/{user}/seguir', [FollowController::class, 'unfollow'])->whereNumber('user')->name('users.unfollow');
});

// Opções (menu lateral para usuário)
Route::middleware('auth')->get('/opcoes', [OptionsController::class, 'index'])->name('options.index');
// Solicitações (criação/edição de jogos em avaliação pelo usuário)
Route::middleware('auth')->group(function () {
    Route::get('/opcoes/solicitacoes/novo', [\App\Domain\Games\Http\Controllers\SolicitationController::class, 'create'])->name('options.requests.create');
    Route::post('/opcoes/solicitacoes', [\App\Domain\Games\Http\Controllers\SolicitationController::class, 'store'])->name('options.requests.store');
    Route::post('/opcoes/solicitacoes/capturar', [\App\Domain\Games\Http\Controllers\SolicitationController::class, 'capture'])->name('options.requests.capture');
    Route::get('/opcoes/solicitacoes/{game}/editar', [\App\Domain\Games\Http\Controllers\SolicitationController::class, 'edit'])->name('options.requests.edit');
    Route::put('/opcoes/solicitacoes/{game}', [\App\Domain\Games\Http\Controllers\SolicitationController::class, 'update'])->name('options.requests.update');
    Route::post('/opcoes/solicitacoes/{game}/n8n', [\App\Domain\Games\Http\Controllers\SolicitationController::class, 'notifyN8n'])->name('options.requests.n8n');
    Route::delete('/opcoes/solicitacoes/{game}', [\App\Domain\Games\Http\Controllers\SolicitationController::class, 'destroy'])->name('options.requests.destroy');
    Route::put('/opcoes/solicitacoes/{game}/liberar', [\App\Domain\Games\Http\Controllers\SolicitationController::class, 'release'])->middleware('role:moderador,admin')->name('options.requests.release');
});

// Cronologias (criação/edição em avaliação pelo usuário)
Route::middleware('auth')->group(function () {
    Route::get('/opcoes/cronologias/novo', [ChronologyController::class, 'create'])->name('options.chronologies.create');
    Route::post('/opcoes/cronologias', [ChronologyController::class, 'store'])->name('options.chronologies.store');
    Route::get('/opcoes/cronologias/{chronology}/editar', [ChronologyController::class, 'edit'])->name('options.chronologies.edit');
    Route::put('/opcoes/cronologias/{chronology}', [ChronologyController::class, 'update'])->name('options.chronologies.update');
    Route::delete('/opcoes/cronologias/{chronology}', [ChronologyController::class, 'destroy'])->name('options.chronologies.destroy');
    Route::put('/opcoes/cronologias/{chronology}/liberar', [ChronologyController::class, 'release'])->middleware('role:admin')->name('options.chronologies.release');
});

// Meu Currículo (somente autenticado)
Route::middleware('auth')->get('/meu-curriculo', [CurriculumController::class, 'index'])->name('curriculum.index');
Route::middleware('auth')->get('/meu-curriculo/cronologias/{chronology}', [ChronologyController::class, 'showMine'])->name('curriculum.chronologies.show.mine');
Route::middleware('auth')->get('/meu-backlog', [BacklogController::class, 'index'])->name('backlog.index');
Route::middleware('auth')->put('/meu-backlog/ordem', [BacklogController::class, 'reorder'])->name('backlog.reorder');
// Currículo de outro usuário (somente autenticado)
Route::get('/curriculo/{user}', [CurriculumController::class, 'show'])->whereNumber('user')->name('curriculum.show');
Route::get('/curriculo/{user}/cronologias/{chronology}', [ChronologyController::class, 'showForUser'])->whereNumber('user')->name('curriculum.chronologies.show');
Route::get('/backlog/{user}', [BacklogController::class, 'show'])->whereNumber('user')->name('backlog.show');

// Gestão de usuários (apenas moderador e admin)
Route::middleware(['auth','role:moderador,admin'])->prefix('admin')->name('admin.')->group(function () {
    Route::get('/dashboard', [DashboardController::class, 'index'])->name('dashboard');
    Route::get('/usuarios', [UserManagementController::class, 'index'])->name('users.index');
    Route::get('/usuarios/{user}/editar', [UserManagementController::class, 'edit'])->name('users.edit');
    Route::put('/usuarios/{user}', [UserManagementController::class, 'update'])->name('users.update');
    Route::put('/usuarios/{user}/bloquear', [UserManagementController::class, 'block'])->name('users.block');
    Route::put('/usuarios/{user}/desbloquear', [UserManagementController::class, 'unblock'])->name('users.unblock');

    Route::get('/cronologias', [ChronologyController::class, 'adminIndex'])
        ->name('chronologies.index')
        ->middleware('role:admin');
    Route::put('/cronologias/{chronology}/liberar', [ChronologyController::class, 'release'])
        ->name('chronologies.release')
        ->middleware('role:admin');

    // Estúdios (moderador e admin)
    Route::get('/estudios', [StudioController::class, 'index'])->name('studios.index');
    Route::get('/estudios/novo', [StudioController::class, 'create'])->name('studios.create');
    Route::post('/estudios', [StudioController::class, 'store'])->name('studios.store');
    Route::get('/estudios/{studio}/editar', [StudioController::class, 'edit'])->name('studios.edit');
    Route::put('/estudios/{studio}', [StudioController::class, 'update'])->name('studios.update');
    Route::delete('/estudios/{studio}', [StudioController::class, 'destroy'])->name('studios.destroy');

    // Plataformas (moderador e admin)
      Route::get('/plataformas', [PlatformController::class, 'index'])->name('platforms.index');
      Route::get('/plataformas/novo', [PlatformController::class, 'create'])->name('platforms.create');
      Route::post('/plataformas', [PlatformController::class, 'store'])->name('platforms.store');
      Route::get('/plataformas/{platform}/editar', [PlatformController::class, 'edit'])->name('platforms.edit');
      Route::put('/plataformas/{platform}', [PlatformController::class, 'update'])->name('platforms.update');
      Route::post('/plataformas/{platform}/carregar-jogos', [PlatformController::class, 'loadGames'])->name('platforms.loadGames');
      Route::delete('/plataformas/{platform}', [PlatformController::class, 'destroy'])->name('platforms.destroy');

    // Marcadores (moderador e admin)
    Route::get('/marcadores', [TagController::class, 'index'])->name('tags.index');
    Route::get('/marcadores/novo', [TagController::class, 'create'])->name('tags.create');
    Route::post('/marcadores', [TagController::class, 'store'])->name('tags.store');
    Route::get('/marcadores/{tag}/editar', [TagController::class, 'edit'])->name('tags.edit');
    Route::put('/marcadores/{tag}', [TagController::class, 'update'])->name('tags.update');
    Route::delete('/marcadores/{tag}', [TagController::class, 'destroy'])->name('tags.destroy');

    // Jogos (moderador e admin)
      Route::get('/jogos', [GamesController::class, 'index'])->name('games.index');
      Route::get('/jogos/novo', [GamesController::class, 'create'])->name('games.create');
      Route::post('/jogos', [GamesController::class, 'store'])->name('games.store');
      Route::get('/jogos/{game}/editar', [GamesController::class, 'edit'])->name('games.edit');
      Route::post('/jogos/capturar', [GamesController::class, 'capture'])->name('games.capture');
      Route::post('/jogos/{game}/capturar-id', [GamesController::class, 'captureById'])->name('games.captureById');
      Route::put('/jogos/{game}', [GamesController::class, 'update'])->name('games.update');
      Route::post('/jogos/{game}/n8n', [GamesController::class, 'notifyN8n'])->name('games.n8n');
    Route::delete('/jogos/{game}/imagens/{image}', [GamesController::class, 'removeImage'])->name('games.images.destroy');
    Route::delete('/jogos/{game}', [GamesController::class, 'destroy'])->name('games.destroy');

    // Diagnóstico detalhado do servidor (somente admin)
    Route::get('/diagnostico', [DiagnosticsController::class, 'index'])
        ->name('diagnostics.index')
        ->middleware('role:admin');

    // Configuração do site (somente admin)
    Route::get('/configuracao', [ConfigController::class, 'index'])
        ->name('config.index')
        ->middleware('role:admin');
    Route::put('/configuracao', [ConfigController::class, 'update'])
        ->name('config.update')
        ->middleware('role:admin');

    // Manual do Sistema (somente admin)
    Route::get('/manual', [\App\Domain\Documentation\Http\Controllers\ManualController::class, 'index'])
        ->name('manual.index')
        ->middleware('role:admin');
});
