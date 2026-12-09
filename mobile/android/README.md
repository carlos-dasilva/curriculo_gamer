# Currículo Gamer para Android

O app roda em Android 8 ou superior, com telas nativas para catálogo, detalhes de jogos, currículo, backlog, coleção e conta. A interface consome JSON da API Laravel e os dados da conta são os mesmos do site. O navegador do sistema abre na autorização do Google e nos links externos escolhidos pelo usuário.

## Instalar

Abra o workflow [Android APK no GitHub Actions](https://github.com/carlos-dasilva/curriculo_gamer/actions/workflows/android.yml), selecione uma execução concluída e baixe o artefato em **Artifacts**. Extraia o ZIP e abra o arquivo `.apk` no Android. O ZIP inclui o SHA-256 do APK.

- **CurriculoGamer** é o APK oficial. O mesmo certificado do app 1.0.1 permite instalar a atualização por cima da versão anterior.
- **CurriculoGamer-previa** é o instalador de teste. Ele tem seu próprio identificador e pode coexistir com o app oficial. O certificado de prévia pode mudar entre execuções. Nesse caso, desinstale a prévia anterior antes de instalar a nova.

Publique as rotas `/api/mobile/v1` e `/app/android/autorizar` no backend antes de distribuir a atualização para uso em produção. A autorização usa o login Google existente, o cache Laravel compartilhado entre as requisições e um retorno ao aplicativo protegido por PKCE. O token de sessão é guardado com o Android Keystore.

Se a API pública móvel ainda responder HTTP 404, o app consulta o catálogo público pelo protocolo JSON do Inertia do site. O login e os dados da conta dependem das rotas móveis.

## API do catálogo

`GET /api/mobile/v1/catalogo` retorna até 30 jogos liberados por página, com o total, a página atual e os links de paginação. Aceita `q` para nome, estúdio, plataforma ou marcador e `sub=1` e `dub=1` para idioma. Use `page` para navegar pelo resultado.

```text
GET /api/mobile/v1/catalogo?q=zelda&sub=1&page=1
```

As rotas em `/api/mobile/v1/conta` usam o token Bearer emitido pela troca do código de autorização em `POST /api/mobile/v1/sessao`. O app permite alterar progresso, informações pessoais do jogo e backlog. A tela de coleção lista os jogos, consoles e acessórios da conta.

## Painel Admin

Contas com papel `moderador` ou `admin` veem **Painel Admin** no menu do avatar e no perfil. As telas são nativas e usam `/api/mobile/v1/conta/admin`, que reaproveita os controladores e validações do painel web por meio do middleware `MobileFormBridge` (redirecionamentos e mensagens flash viram JSON).

- `GET /conta/admin` — resumo de jogos por status e de usuários.
- `GET|POST /conta/admin/jogos`, `GET /conta/admin/jogos/opcoes`, `POST /conta/admin/jogos/capturar`, `GET|PUT|DELETE /conta/admin/jogos/{id}` — listagem, cadastro, captura RAWG, edição e exclusão.
- `GET /conta/admin/solicitacoes`, `PUT /conta/admin/solicitacoes/{id}/liberar`, `DELETE /conta/admin/solicitacoes/{id}` — revisão das solicitações.
- `GET /conta/admin/usuarios`, `GET|PUT /conta/admin/usuarios/{id}`, `PUT /conta/admin/usuarios/{id}/bloquear|desbloquear` — usuários, papéis e bloqueios.

Estúdios, plataformas, marcadores, cronologias, coleção, configuração, diagnóstico e manual continuam apenas no site.

## Build e assinatura

Use Java 17 e o SDK Android com `platforms;android-36` e `build-tools;36.0.0`. Na pasta `mobile/android`, execute `bash gradlew assembleDebug` para gerar `app/build/outputs/apk/debug/app-debug.apk`.

Na branch `main`, o workflow gera o APK oficial quando encontra os secrets `ANDROID_KEYSTORE_BASE64` e `ANDROID_KEYSTORE_PASSWORD`. O primeiro é o conteúdo do keystore PKCS#12 em Base64 e o segundo é sua senha. O alias é `curriculo-gamer`. Configure os dois em **Settings → Secrets and variables → Actions**. O workflow verifica se o certificado usado corresponde ao publicado pelo site. Guarde a chave e a senha em local seguro para poder assinar futuras atualizações.
