<?php

namespace App\Domain\Auth\Services;

use App\Models\User;
use Illuminate\Support\Facades\Cache;

class MobileSessions
{
    public function authorize(User $user, string $challenge): string
    {
        $code = $this->secret();
        $saved = Cache::put($this->key('code', $code), [
            'user_id' => $user->id,
            'challenge' => $challenge,
        ], now()->addMinutes(2));
        abort_unless($saved, 503, 'A autorização está temporariamente indisponível.');

        return $code;
    }

    public function exchange(string $code, string $verifier): ?string
    {
        $key = $this->key('code', $code);

        return Cache::lock($key.':lock', 10)->block(3, function () use ($key, $verifier) {
            $authorization = Cache::get($key);
            $challenge = $this->base64Url(hash('sha256', $verifier, true));
            if (!is_array($authorization) || !hash_equals($authorization['challenge'], $challenge)) {
                return null;
            }

            $user = User::find($authorization['user_id']);
            if (!$user || $user->is_blocked) {
                return null;
            }

            $token = $this->secret();
            abort_unless(Cache::put($this->key('token', $token), $user->id, now()->addDays(30)), 503);
            Cache::forget($key);

            return $token;
        });
    }

    public function user(string $token): ?User
    {
        $id = Cache::get($this->key('token', $token));
        $user = $id ? User::find($id) : null;

        return $user && !$user->is_blocked ? $user : null;
    }

    public function revoke(string $token): void
    {
        Cache::forget($this->key('token', $token));
    }

    private function key(string $type, string $secret): string
    {
        return 'mobile:'.$type.':'.hash('sha256', $secret);
    }

    private function secret(): string
    {
        return $this->base64Url(random_bytes(32));
    }

    private function base64Url(string $value): string
    {
        return rtrim(strtr(base64_encode($value), '+/', '-_'), '=');
    }
}
