<?php

namespace Tests\Feature;

use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\Http;
use Tests\TestCase;

class AndroidDownloadTest extends TestCase
{
    public function test_guest_is_sent_to_the_latest_release_apk(): void
    {
        Cache::forget('android:latest-release');
        $apk = 'https://github.com/carlos-dasilva/curriculo_gamer/releases/download/android-v9.9.9/CurriculoGamer-9.9.9.apk';
        Http::fake(['api.github.com/*' => Http::response(['tag_name' => 'android-v9.9.9', 'body' => 'Novidades', 'assets' => [
            ['name' => 'CurriculoGamer-9.9.9.apk.sha256', 'browser_download_url' => $apk.'.sha256'],
            ['name' => 'CurriculoGamer-9.9.9.apk', 'browser_download_url' => $apk],
        ]])]);

        $this->get('/app/android/baixar')->assertRedirect($apk);
        $this->get('/app/android/baixar')->assertRedirect($apk);
        $this->getJson('/api/mobile/v1/versao')->assertOk()
            ->assertJsonPath('version', '9.9.9')
            ->assertJsonPath('notes', 'Novidades')
            ->assertJsonPath('download_url', route('mobile.android.download'));
        Http::assertSentCount(1);
    }

    public function test_falls_back_to_the_releases_page_when_github_is_unavailable(): void
    {
        Cache::forget('android:latest-release');
        Http::fake(['api.github.com/*' => Http::response([], 503)]);

        $this->get('/app/android/baixar')
            ->assertRedirect('https://github.com/carlos-dasilva/curriculo_gamer/releases/latest');
        $this->getJson('/api/mobile/v1/versao')->assertOk()->assertJsonPath('version', null);
    }
}
