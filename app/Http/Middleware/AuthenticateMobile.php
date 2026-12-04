<?php

namespace App\Http\Middleware;

use App\Domain\Auth\Services\MobileSessions;
use Closure;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Auth;
use Symfony\Component\HttpFoundation\Response;

class AuthenticateMobile
{
    public function __construct(private MobileSessions $sessions) {}

    public function handle(Request $request, Closure $next): Response
    {
        $token = $request->bearerToken() ?? '';
        abort_unless(preg_match('/^[A-Za-z0-9_-]{43}$/D', $token), 401);
        $user = $this->sessions->user($token);
        abort_unless($user, 401);

        Auth::setUser($user);
        $request->setUserResolver(fn () => $user);

        $response = $next($request);
        $response->headers->set('Cache-Control', 'private, no-store');

        return $response;
    }
}
