# Otaku Life Teste — 1.3.4.1

Segundo app leitor de mangá/manhwa/anime, **separado do Otaku Life** (pacote
`com.multifontes.leitor.teste`, instala ao lado sem apagar o outro),
montado **do zero com bibliotecas open-source da comunidade** (Rota B,
escolhida pelo usuário em 15/12/2026). A pesquisa de bibliotecas está em
`research-libraries.md`.

## Stack (Rota B)

| Peça | Escolha |
|---|---|
| UI base | Compose + Material 3 |
| Imagens | Coil 3.6.3 |
| Leitor/zoom | Telephoto 0.19.0 |
| Player | Media3 ExoPlayer 1.6.1 + libmpv 1.4.0 |
| Animações | Lottie 6.7.1 |
| Banco | Room 2.7.1 |
| Preferências | DataStore |
| Downloads | Fetch + WorkManager (pendente — ver STATUS.md) |
| Backup | kotlinx-serialization (formato `.tachibk`, importa os backups do Komikku/Mihon) |

## Fontes

As mesmas do Otaku Life: MangaFlix, Manhastro, AnimeFire. Nada de
conteúdo +18. Sem Animes Online.

## Licença / GPL

O app inclui o **libmpv 1.4.0 (GPL-3.0)** — é o que leva o APK universal
aos 100–150 MB. O repositório é público, por isso a obrigação GPL de
oferecer o código-fonte fica satisfeita com o próprio repo.

## Build

Base igual à do Otaku Life: Kotlin 2.2.21, KSP 2.2.21-2.0.5, AGP 8.9.2,
Gradle 8.14, compileSdk/targetSdk 35, minSdk 26. Cada push na `main`
gera a APK de debug no GitHub Actions (artefacto
`leitor-teste-debug-apk`).

A keystore de debug é a mesma do Otaku Life (`debug.keystore.b64` no
repo; chave de debug pública, sem identidade real) — garante a mesma
assinatura em todos os builds.

## Estado

Ver `STATUS.md`.
