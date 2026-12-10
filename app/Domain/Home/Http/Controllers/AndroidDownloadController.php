<?php

namespace App\Domain\Home\Http\Controllers;

use Illuminate\Http\JsonResponse;
use Illuminate\Http\RedirectResponse;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Str;

/** Release mais recente do app Android no GitHub: download e aviso de atualização. */
class AndroidDownloadController
{
    private const REPOSITORY = 'carlos-dasilva/curriculo_gamer';
    private const CACHE_KEY = 'android:latest-release';

    public function __invoke(): RedirectResponse
    {
        $release = $this->latest();

        return redirect()->away($release['apk'] ?? 'https://github.com/'.self::REPOSITORY.'/releases/latest');
    }

    /** Usado pelo app para avisar sobre uma versão nova. */
    public function version(): JsonResponse
    {
        $release = $this->latest();

        return response()->json([
            'version' => $release['version'] ?? null,
            'notes' => $release['notes'] ?? null,
            'download_url' => route('mobile.android.download'),
        ])->header('Cache-Control', 'public, max-age=600');
    }

    /** @return array{version: ?string, apk: string, notes: ?string}|null */
    private function latest(): ?array
    {
        $cached = Cache::get(self::CACHE_KEY);
        if (is_array($cached)) return $cached;

        $release = $this->fetch();
        if ($release) Cache::put(self::CACHE_KEY, $release, now()->addMinutes(30));

        return $release;
    }

    private function fetch(): ?array
    {
        try {
            $response = Http::timeout(5)
                ->withHeaders(['Accept' => 'application/vnd.github+json', 'User-Agent' => 'curriculo-gamer-site'])
                ->get('https://api.github.com/repos/'.self::REPOSITORY.'/releases/latest');
            if (!$response->ok()) return null;

            foreach ((array) $response->json('assets', []) as $asset) {
                $link = (string) ($asset['browser_download_url'] ?? '');
                if (Str::endsWith(strtolower((string) ($asset['name'] ?? '')), '.apk')
                    && Str::startsWith($link, 'https://github.com/'.self::REPOSITORY.'/releases/download/')) {
                    $tag = (string) $response->json('tag_name', '');

                    return [
                        'version' => preg_match('/^android-v(\d+(?:\.\d+){0,3})$/', $tag, $match) ? $match[1] : null,
                        'apk' => $link,
                        'notes' => Str::limit(trim((string) $response->json('body', '')), 1200),
                    ];
                }
            }
        } catch (\Throwable) {
            // Sem acesso ao GitHub, a página de Releases continua sendo um destino válido.
        }

        return null;
    }
}
