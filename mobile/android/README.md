# Currículo Gamer para Android

O app abre a interface responsiva do Currículo Gamer em uma Trusted Web Activity. A partir do Android 8, ele usa um navegador compatível para preservar a sessão do site e o login pelo Google. A tela inicial em `/app` busca o catálogo na API JSON. Os detalhes de jogos, o currículo, o backlog e a coleção usam as próprias rotas do site, com as permissões da conta.

## Instalar

Abra o workflow [Android APK no GitHub Actions](https://github.com/carlos-dasilva/curriculo_gamer/actions/workflows/android.yml), selecione uma execução concluída e baixe o artefato em **Artifacts**. Extraia o ZIP e abra o arquivo `.apk` no Android. O ZIP inclui o SHA-256 do APK.

- **CurriculoGamer** é o APK oficial. O navegador valida a assinatura em `/.well-known/assetlinks.json` para exibir o site sem a barra de endereço.
- **CurriculoGamer-previa** é o instalador de teste, com seu próprio identificador. Ele abre uma aba do navegador com a barra de endereço e pode coexistir com o app oficial. O certificado de prévia pode mudar entre execuções. Nesse caso, desinstale a prévia anterior antes de instalar a nova.

Antes do deploy do backend, o APK abre o site publicado em uma aba do navegador. Após o deploy, o site redireciona a abertura para `/app` e habilita a consulta da API do catálogo. A associação com o domínio permite abrir o app oficial sem a barra de endereço.

## API do catálogo

`GET /api/mobile/v1/catalogo` retorna até 30 jogos liberados por página, com o total, a página atual e os links de paginação. Aceita `q` para nome, estúdio, plataforma ou marcador e `sub=1` e `dub=1` para idioma. Use `page` para navegar pelo resultado.

```text
GET /api/mobile/v1/catalogo?q=zelda&sub=1&page=1
```

## Build e assinatura

Use Java 17 e o SDK Android com `platforms;android-36` e `build-tools;36.0.0`. Na pasta `mobile/android`, execute `bash gradlew assembleDebug` para gerar `app/build/outputs/apk/debug/app-debug.apk`.

Na branch `main`, o workflow gera o APK oficial quando encontra os secrets `ANDROID_KEYSTORE_BASE64` e `ANDROID_KEYSTORE_PASSWORD`. O primeiro é o conteúdo do keystore PKCS#12 em Base64 e o segundo é sua senha. O alias é `curriculo-gamer`. Configure os dois em **Settings → Secrets and variables → Actions**. O workflow verifica se o certificado usado corresponde ao publicado pelo site. Guarde a chave e a senha em local seguro para poder assinar futuras atualizações.
