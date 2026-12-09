<?php

namespace App\Http\Middleware;

use Closure;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Symfony\Component\HttpFoundation\Response;

/**
 * Permite que o app Android use as mesmas ações do painel web.
 * Os controladores do site respondem com redirecionamentos e mensagens flash;
 * aqui eles viram JSON, sem persistir sessão para o token móvel.
 */
class MobileFormBridge
{
    private const FLASH = ['success', 'error', 'duplicate_game_url'];

    public function handle(Request $request, Closure $next): Response
    {
        if (!$request->hasSession()) {
            $request->setLaravelSession(app('session.store'));
        }

        $response = $next($request);
        if (!$response instanceof RedirectResponse) {
            return $response;
        }

        $session = $response->getSession() ?? $request->session();
        $error = $session->get('error');
        $success = $session->get('success');
        $session->forget(self::FLASH);

        if (is_string($error) && $error !== '') {
            return response()->json(['message' => $error], 422);
        }

        $path = (string) parse_url($response->getTargetUrl(), PHP_URL_PATH);
        $id = preg_match('#/admin/jogos/(\d+)/editar$#', $path, $match) ? (int) $match[1] : null;

        return response()->json([
            'ok' => true,
            'message' => is_string($success) && $success !== '' ? $success : 'Alterações salvas.',
            'id' => $id,
        ]);
    }
}
