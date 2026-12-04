<!doctype html>
<html lang="pt-BR">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Entrar no Currículo Gamer</title>
    <style>
        body { font: 1rem system-ui, sans-serif; background: #0b1021; color: #eff2ff; margin: 0; padding: 1.5rem; }
        main { max-width: 27rem; margin: 12vh auto 0; background: #172038; border-radius: 1rem; padding: 1.5rem; }
        a, button { display: inline-block; font: inherit; font-weight: 600; background: #cfc6ff; color: #111827; padding: .75rem 1rem; border: 0; border-radius: .6rem; text-decoration: none; }
    </style>
</head>
<body>
<main>
    @isset($returnUrl)
        <h1>Conta autorizada</h1>
        <a href="{{ $returnUrl }}">Voltar ao Currículo Gamer</a>
    @else
        <h1>Entrar no Currículo Gamer</h1>
        <p>Autorize o aplicativo Android a usar sua conta de {{ $user->name }}.</p>
        <form method="post" action="{{ route('mobile.android.authorize') }}">
            @csrf
            @foreach ($inputs as $name => $value)
                <input type="hidden" name="{{ $name }}" value="{{ $value }}">
            @endforeach
            <button type="submit">Autorizar aplicativo</button>
        </form>
    @endisset
</main>
</body>
</html>
