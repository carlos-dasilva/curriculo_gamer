<?php

use App\Domain\Games\Http\Controllers\Api\GameSyncController;
use App\Domain\Games\Http\Controllers\Api\MobileCatalogController;
use App\Domain\Auth\Http\Controllers\MobileLoginController;
use App\Domain\Games\Http\Controllers\Api\MobileAccountController;
use App\Domain\Games\Http\Controllers\Api\MobileAdminController;
use App\Domain\Games\Http\Controllers\GameController;
use App\Domain\Games\Http\Controllers\SolicitationController;
use App\Domain\Users\Http\Controllers\UserManagementController;
use App\Http\Middleware\MobileFormBridge;
use App\Domain\Games\Http\Controllers\BacklogController;
use App\Domain\Games\Http\Controllers\CurriculumController;
use App\Domain\Games\Http\Controllers\PublicGameController;
use App\Http\Middleware\AuthenticateMobile;
use Illuminate\Support\Facades\Route;

Route::prefix('mobile/v1')->middleware('throttle:mobile-catalog')->group(function () {
    Route::get('/catalogo', MobileCatalogController::class)->name('api.mobile.v1.catalog');
    Route::get('/versao', [\App\Domain\Home\Http\Controllers\AndroidDownloadController::class, 'version'])
        ->name('api.mobile.v1.version');
    Route::post('/sessao', [MobileLoginController::class, 'exchange'])->middleware('throttle:12,1');

    Route::prefix('conta')->middleware(AuthenticateMobile::class)->group(function () {
        Route::get('/', [MobileAccountController::class, 'profile']);
        Route::delete('/sessao', [MobileLoginController::class, 'logout']);
        Route::get('/curriculo', [CurriculumController::class, 'mobile']);
        Route::get('/backlog', [BacklogController::class, 'mobile']);
        Route::put('/backlog/ordem', [BacklogController::class, 'reorder']);
        Route::get('/colecao/{kind}', [MobileAccountController::class, 'collection'])
            ->whereIn('kind', ['jogos', 'consoles', 'acessorios']);
        Route::prefix('jogos/{game}')->whereNumber('game')->group(function () {
            Route::get('/', [PublicGameController::class, 'mobile']);
            Route::post('/backlog', [BacklogController::class, 'store']);
            Route::delete('/backlog', [BacklogController::class, 'destroy']);
            Route::post('/plataformas/{platform}/status', [MobileAccountController::class, 'progress'])
                ->whereNumber('platform');
            Route::post('/minhas-informacoes', [MobileAccountController::class, 'saveGameInfo']);
        });

        // Painel administrativo nativo: reaproveita controladores e regras do site.
        Route::prefix('admin')->middleware(['role:moderador,admin', MobileFormBridge::class])->group(function () {
            Route::get('/', [MobileAdminController::class, 'summary']);

            Route::get('/jogos', [MobileAdminController::class, 'games']);
            Route::get('/jogos/opcoes', [MobileAdminController::class, 'options']);
            Route::post('/jogos/capturar', [GameController::class, 'capture'])->middleware('throttle:20,1');
            Route::post('/jogos', [GameController::class, 'store']);
            Route::prefix('jogos/{game}')->whereNumber('game')->group(function () {
                Route::get('/', [MobileAdminController::class, 'game']);
                Route::put('/', [GameController::class, 'update']);
                Route::delete('/', [GameController::class, 'destroy']);
            });

            Route::get('/solicitacoes', [MobileAdminController::class, 'requests']);
            Route::put('/solicitacoes/{game}/liberar', [SolicitationController::class, 'release'])->whereNumber('game');
            Route::delete('/solicitacoes/{game}', [SolicitationController::class, 'destroy'])->whereNumber('game');

            Route::get('/usuarios', [MobileAdminController::class, 'users']);
            Route::prefix('usuarios/{user}')->whereNumber('user')->group(function () {
                Route::get('/', [MobileAdminController::class, 'user']);
                Route::put('/', [UserManagementController::class, 'update']);
                Route::put('/bloquear', [UserManagementController::class, 'block']);
                Route::put('/desbloquear', [UserManagementController::class, 'unblock']);
            });
        });
    });
});

Route::prefix('sync')
    ->middleware(['throttle:sync-api', 'sync.token'])
    ->group(function () {
        Route::get('/ping', [GameSyncController::class, 'ping'])->name('api.sync.ping');
        Route::get('/tags-catalog', [GameSyncController::class, 'tagsCatalog'])->name('api.sync.tags_catalog');
        Route::get('/next-game', [GameSyncController::class, 'next'])->name('api.sync.next');
        Route::get('/games/rawg/{rawgId}', [GameSyncController::class, 'rawg'])
            ->whereNumber('rawgId')
            ->name('api.sync.rawg');
        Route::post('/games', [GameSyncController::class, 'store'])->name('api.sync.store');
        Route::post('/games/{game}', [GameSyncController::class, 'update'])
            ->whereNumber('game')
            ->name('api.sync.update');
    });
