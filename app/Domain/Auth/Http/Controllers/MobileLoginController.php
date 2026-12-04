<?php

namespace App\Domain\Auth\Http\Controllers;

use App\Domain\Auth\Services\MobileSessions;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Http\Response;
use Illuminate\Validation\Rule;

class MobileLoginController
{
    private const CLIENTS = [
        'br.com.curriculogamer.app',
        'br.com.curriculogamer.app.preview',
    ];

    private const RANDOM_VALUE = ['required', 'string', 'regex:/^[A-Za-z0-9_-]{43}$/D'];

    public function confirm(Request $request): Response
    {
        return response()->view('mobile.authorize', [
            'inputs' => $this->inputs($request),
            'user' => $request->user(),
        ])->header('Cache-Control', 'no-store')->header('Referrer-Policy', 'no-referrer');
    }

    public function authorize(Request $request, MobileSessions $sessions): Response
    {
        $inputs = $this->inputs($request);
        $code = $sessions->authorize($request->user(), $inputs['challenge']);

        return response()->view('mobile.authorize', [
            'returnUrl' => $inputs['client'].'://oauth?'.http_build_query([
                'state' => $inputs['state'],
                'code' => $code,
            ]),
        ])->header('Cache-Control', 'no-store')->header('Referrer-Policy', 'no-referrer');
    }

    public function exchange(Request $request, MobileSessions $sessions): JsonResponse
    {
        $inputs = $request->validate([
            'code' => self::RANDOM_VALUE,
            'verifier' => self::RANDOM_VALUE,
        ]);
        $token = $sessions->exchange($inputs['code'], $inputs['verifier']);
        abort_unless($token, 401, 'A autorização expirou ou é inválida.');

        return response()->json(['token' => $token])->header('Cache-Control', 'no-store');
    }

    public function logout(Request $request, MobileSessions $sessions): JsonResponse
    {
        $sessions->revoke($request->bearerToken());

        return response()->json(['ok' => true])->header('Cache-Control', 'no-store');
    }

    private function inputs(Request $request): array
    {
        return $request->validate([
            'client' => ['required', 'string', Rule::in(self::CLIENTS)],
            'state' => self::RANDOM_VALUE,
            'challenge' => self::RANDOM_VALUE,
        ]);
    }
}
