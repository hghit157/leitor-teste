# Pesquisa de bibliotecas — App teste 1.3.4.1 ("Otaku Life Teste")

**Data:** 15/12/2026
**Objetivo:** segundo app leitor de mangá/manhwa/anime, SEPARADO do Otaku Life (pacote diferente, instala ao lado sem apagar o outro), construído com bibliotecas open-source da comunidade no GitHub. O usuário quer algo bonito, completo e funcional e espera um APK de 100 a 150 MB.
**Escopo desta pesquisa:** só mapeamento. Nenhum código foi escrito, nada foi publicado.

> **Aviso honesto sobre tamanho, antes de tudo:** APK grande não é sinal de qualidade por si só. O que deixa um APK com 100–150 MB são bibliotecas nativas (`.so`, uma cópia por arquitetura de CPU) e assets embutidos (fontes, imagens, vídeos) — não a quantidade de funções. Um app pode ser completo e bonito com 25 MB. Os 100–150 MB são alcançáveis de forma legítima (ver §7), mas quase todo esse peso é código nativo que o celular nem usa (as outras arquiteturas) ou conteúdo embutido. Se a meta for "baixar e instalar rápido", menor é melhor; se a meta for "APK grandão", o caminho é empilhar nativo + assets — e este relatório mostra como, com os custos de cada escolha.

---

## 1. Decisão de base: fork de um leitor pronto ou montar do zero?

Existem dois caminhos — e esta é a decisão que mais muda o projeto.

### Rota A — Fork do Mihon (recomendada se a prioridade é "completo logo")
O Mihon já É um leitor completo: biblioteca, leitor com todos os modos, downloads, backup, extensões, trackers. Forcar ele dá um app funcional no dia 1, e o trabalho vira personalizar (tema, telas, fontes, player de anime).

| Projeto | Repo | Licença | Estado |
|---|---|---|---|
| **Mihon** (sucessor do Tachiyomi) | https://github.com/mihonapp/mihon | Apache 2.0 | ✅ Ativo — v0.21.3 (25/10/2026), ~26 mil estrelas, APK próprio ~68 MB |
| **Komikku** (fork do Mihon/SY, o que o usuário já usa) | https://github.com/komikku-app/komikku | Apache 2.0 | ✅ Ativo — último push 11/12/2026, ~5,1 mil estrelas |
| **TachiyomiJ2K** | https://github.com/Jays2Kings/tachiyomiJ2K | Apache 2.0 | ✅ Ativo de novo — v1.8.0 (09/08/2026) e v1.8.1, após ~2,5 anos parado |
| Tachiyomi (original) | https://github.com/tachiyomiorg/tachiyomi | Apache 2.0 | ❌ **MORTO** — encerrado em 13/01/2024, repositório apagado (404). Não usar como base. |
| Aniyomi (mangá + anime, player mpv) | https://github.com/aniyomiorg/aniyomi | Apache 2.0 | ❌ **ARQUIVADO** — último push 14/09/2026, arquivado ~11/11/2026. APK universal ~80 MB. Não usar como base ativa. |
| Kotatsu | — | Apache 2.0 | ❌ Arquivado (último push 04/11/2025). |
| Tadami (fork ativo do Aniyomi) | https://github.com/andarcanum/Tadami-Aniyomi-fork | Apache 2.0 | ✅ Ativo — releases semanais, foco em UI |

Apache 2.0 permite forkar, modificar e distribuir, até comercialmente — desde que se mantenham os avisos de copyright/licença. É a licença mais segura para este projeto.

**Custo da Rota A:** o código do Mihon é enorme e mistura Views antigas com Compose; personalizar fundo dá trabalho, e cada atualização do upstream precisa ser mesclada.

### Rota B — Montar do zero com componentes da comunidade (recomendada se a prioridade é "app dele, limpo")
Usar as bibliotecas abaixo como peças. Mais trabalho, mas o app nasce com a identidade do Otaku Life, sem herdar arquitetura alheia. É a rota que o resto deste relatório detalha.

---

## 2. Leitor de mangá (páginas, zoom, modos de leitura, pré-carregamento)

| Biblioteca | Repo | Licença | O que faz | Peso aprox. no APK |
|---|---|---|---|---|
| **Telephoto** | https://github.com/saket/telephoto | Apache 2.0 | Zoom/pan em Compose (`ZoomableImage`), sub-amostragem automática de imagens grandes (não estoura a memória), integração com Coil 3 e Glide. É a peça que falta no leitor atual para zoom de verdade. Ativo (v0.19.0, commits em 2026). | ~0,5–1 MB (estimativa) |
| **Zoomable** (alternativa) | https://github.com/usuiat/Zoomable | (não verificada nesta pesquisa — confirmar antes de usar) | `Modifier.zoomable()` simples para Compose. Citada pela comunidade como alternativa ao Telephoto. | ~0,5 MB (estimativa) |

O pré-carregamento de páginas não precisa de biblioteca: é o Coil (cache + `prefetch`) combinado com um pager que carrega N páginas à frente — o Mihon faz assim, e o Otaku Life atual já faz parecido.

---

## 3. Player de vídeo/anime (e legendas)

| Biblioteca | Repo | Licença | O que faz | Peso aprox. no APK |
|---|---|---|---|---|
| **AndroidX Media3 (ExoPlayer)** ✅ recomendado | https://github.com/androidx/media | Apache 2.0 | Player oficial do Google. HLS/DASH, seleção de qualidade e de áudio, legendas WebVTT/SRT embutidas e externas nativas. Ativo (v1.11.0, ago/2026). É o que o Otaku Life já usa. | ~2–4 MB (estimativa, exoplayer + hls + ui) |
| **libmpv** (player estilo Aniyomi) | https://github.com/midasvo/libmpv-android (AAR no Maven Central, `io.github.midasvo:libmpv`) — fork de `jarnedemeulemeester/libmpv-android` | **GPL-3.0** (o AAR inteiro; o código do wrapper é MIT, mas o binário inclui FFmpeg GPL) | mpv + FFmpeg + libplacebo num AAR. Reproduz praticamente tudo, shaders, legendas avançadas (ASS), o player mais potente que existe no Android. O mpv-android (app) tem APK universal de ~117 MB (release 2026-09-17: 117,5 MB) — quase tudo `.so` por ABI. | **~20–35 MB por ABI** (estimativa; universal com 4 ABIs passa de 100 MB sozinho) |
| **mpv-android** (app, só referência) | https://github.com/mpv-android/mpv-android | MIT (o app; o libmpv dentro é GPL) | ⚠️ **Não é biblioteca** — o próprio README diz que não dá para importar como AAR. Serve como referência de como integrar o libmpv. | — |

**Sobre legendas:** o Media3 já resolve legendas (SRT/VTT) sem peso extra. O libmpv resolve até ASS/SSA estilizado, que é o formato de fansub — é o único motivo real para pagar o preço (tamanho + GPL) do mpv.

### FFmpeg (só se precisar converter/extrair — o player NÃO precisa dele)

| Biblioteca | Repo | Licença | Estado | Peso aprox. no APK |
|---|---|---|---|---|
| **arthenica/ffmpeg-kit** | https://github.com/arthenica/ffmpeg-kit | LGPL/GPL conforme o pacote | ❌ **APOSENTADO** em 06/01/2025, repo arquivado, binários removidos do Maven Central. Não usar. | min universal ~70 MB; full universal ~120 MB (relato de issue do projeto; split por ABI divide por ~4–5) |
| **FFmpegKitNext** (sucessor oficial) | https://github.com/arthenica/ffmpeg-kit-next | LGPL v3.0 (pacotes "full" com x264/x265 viram GPL) | ✅ Ativo — v9.0.2 (24/10/2026). **Source-only**: não publica binários prontos, precisa compilar com Nix. Trabalhoso. | build mínimo ~13 MB (AAR); full GPL arm64 ~44 MB de `.so` |
| **ffmpegkit-maintained** (fork com binários) | https://github.com/ffmpegkit-maintained/ffmpeg | LGPL/GPL conforme variante | ✅ Ativo — publica no Maven Central (`dev.ffmpegkit-maintained`, v8.1.7), binários prontos. | igual ao ffmpeg-kit: min ~30–38 MB, vídeo ~94–150 MB (comprimido, universal) |

**Regra de ouro do FFmpeg:** pacote `min`/`https` (LGPL) pode ir num app fechado; pacote `full`/`full-gpl` (x264, x265 e outros GPL) **obriga o app a cumprir a GPL** — ou seja, publicar o código-fonte. Se o app teste for fechado, ficar no LGPL.

---

## 4. Carregamento/cache de imagens

| Biblioteca | Repo | Licença | O que faz | Peso aprox. no APK |
|---|---|---|---|---|
| **Coil 3** ✅ recomendado | https://github.com/coil-kt/coil | Apache 2.0 | Loader Kotlin-first, feito para Compose e coroutines, cache memória+disco, GIF/SVG opcionais. Ativo (~12 mil estrelas). É o que o Otaku Life já usa. | ~0,5–1 MB (+ OkHttp/Okio que o app já tem) |
| **Glide** | https://github.com/bumptech/glide | BSD-2-Clause (parte MIT/Apache) | O loader mais maduro do Android, cache agressivo, mais formatos e transformações. Melhor para apps em Views; em Compose o Coil é mais natural. | ~1–2 MB (estimativa; maior que o Coil) |

---

## 5. Animações e UI rica

| Biblioteca | Repo | Licença | O que faz | Peso aprox. no APK |
|---|---|---|---|---|
| **Material 3 (Compose)** | https://github.com/androidx/androidx (`androidx.compose.material3`) | Apache 2.0 | Componentes oficiais do Google: botões, cards, bottom sheets, temas, cores dinâmicas. Base de qualquer UI moderna. | já vem no app; incremental ~1–2 MB |
| **Lottie** | https://github.com/airbnb/lottie-android | Apache 2.0 | Animações After Effects (JSON) renderizadas nativamente — loadings, empty states, transições bonitas. Ativo (v6.7.1). | ~1–2 MB + os JSONs (cada animação ~10–100 KB) |
| **Compose Animation** | AndroidX (`androidx.compose.animation`) | Apache 2.0 | Transições entre telas, shared element, animações de lista. Já faz parte do Compose. | incluído no Compose |

---

## 6. Banco de dados local e downloads

| Biblioteca | Repo | Licença | O que faz | Peso aprox. no APK |
|---|---|---|---|---|
| **Room** | AndroidX (`androidx.room`) | Apache 2.0 | Banco SQLite com verificação de SQL em compilação. Biblioteca, progresso, histórico. | ~1–2 MB (estimativa) |
| **DataStore** | AndroidX (`androidx.datastore`) | Apache 2.0 | Preferências/ajustes (substitui o SharedPreferences). | ~0,5 MB (estimativa) |
| **WorkManager** | AndroidX (`androidx.work`) | Apache 2.0 | Trabalho em segundo plano garantido: atualizar biblioteca, downloads que sobrevivem ao app fechado. | ~1 MB (estimativa) |
| **Fetch** | https://github.com/tonyofrancis/Fetch | Apache 2.0 | Gerenciador de downloads: pausa/retomar, múltiplas conexões, notificações, banco próprio. Ativo (v3.5.0, +100 correções). Alternativa/complemento ao WorkManager para baixar capítulos. | ~1 MB (estimativa) |
| PRDownloader | https://github.com/amitshekhariitbhu/PRDownloader | ⚠️ licença não confirmada nesta pesquisa — verificar antes de usar | Downloader com pausa/retomar e banco para continuar após o app morrer. Projeto parado há anos (última versão 1.0.2). **Não recomendado** — Fetch faz o mesmo e está ativo. | ~0,5 MB |

---

## 7. Backup/sincronização e temas

- **Backup (padrão da comunidade):** exportar/importar um JSON com biblioteca + progresso + ajustes. O Mihon usa o formato `.tachibk` (JSON) — se o app teste falar o mesmo formato, ele **importa os backups do Komikku/Mihon** que o usuário já tem. Biblioteca para isso: **kotlinx-serialization** (https://github.com/Kotlin/kotlinx.serialization, Apache 2.0).
- **Sincronização em nuvem:** **não existe um padrão comunitário** — o Mihon não tem sync. As opções são: backup manual (arquivo), Google Drive API (conta do usuário, trabalhoso) ou servidor próprio (fora do escopo grátis). Para o app teste, backup em arquivo é o certo.
- **Temas:** Material 3 + `AppCompatDelegate`/Compose já resolvem claro/escuro/preto absoluto e cor de destaque — sem biblioteca extra. O Komikku tem "cor do tema a partir da capa" como diferencial; isso é código próprio, não biblioteca.

---

## 8. O que realmente leva um APK a 100–150 MB

Números reais encontrados na pesquisa (não estimativas):

| Item | Tamanho real observado |
|---|---|
| Mihon (APK) | ~68 MB |
| Aniyomi (APK universal) | ~80 MB |
| mpv-android (APK universal, release 2026-09-17) | 117,5 MB |
| ffmpeg-kit `min` (APK universal) | ~70 MB |
| ffmpeg-kit `full` (APK universal) | ~120 MB |
| ffmpeg-kit `full` com split por ABI | ~56 MB (1 ABI) |
| App real de 145 MB auditado (artigo) | `res/` 68 MB (47%) + `lib/` 38 MB (26%) + `assets/` 24 MB (17%) + `classes.dex` 12 MB (8%) |

**As regras do peso:**

1. **Bibliotecas nativas (`.so`) são o nº 1.** Um APK universal carrega a mesma biblioteca compilada para 4 arquiteturas (arm64-v8a, armeabi-v7a, x86, x86_64). O celular usa só UMA — as outras 3 são peso morto no download. É por isso que mpv/FFmpeg explodem o tamanho: cada ABI carrega dezenas de MB de `.so`.
2. **Recursos/imagens (`res/`) são o nº 2.** PNG em 5 densidades = 5 arquivos; uma splash em alta pode pesar 5–10 MB sozinha. WebP e vetores resolvem; foto embutida não tem atalho.
3. **Assets (`assets/`) são o nº 3.** Tudo ali vai verbatim: fontes, vídeos tutoriais, JSONs. Uma família de fonte completa pesa MBs; fontes CJK (japonês/chinês) passam de 15 MB por peso.
4. **Código (`classes.dex`) quase nunca é o problema** — num app de 145 MB, o código era só 8%.
5. **Universal vs. por aparelho:** com AAB/split, o usuário baixa ~1/4 do APK universal. Como o usuário distribui APK direto (GitHub/nightly.link), o universal é o que ele entrega — então 100–150 MB no arquivo = 100–150 MB no download dele.

### Tabela de impacto de tamanho (resumo)

| Componente | APK universal | Por aparelho (1 ABI) |
|---|---|---|
| Base Kotlin + Compose + Material 3 + Room + WorkManager + DataStore + Coil + Lottie | ~15–25 MB | ~15–25 MB |
| + Media3 ExoPlayer (HLS/UI) | +2–4 MB | +2–4 MB |
| + Telephoto (zoom) | +0,5–1 MB | +0,5–1 MB |
| + libmpv (no lugar do Media3) | +80–120 MB | +20–35 MB |
| + FFmpeg `min` (LGPL) | +50–70 MB | +13–18 MB |
| + FFmpeg `full` (GPL) | +100–130 MB | +25–45 MB |
| + Assets pesados (fontes, imagens HD, Lottie, vídeos) | +10–40 MB | +10–40 MB |
| **Total estimado — shortlist recomendada (§9)** | **~110–150 MB** | **~50–70 MB** |

(Valores com "~" são estimativas baseadas nos números reais acima e no tamanho típico desses AARs; os valores sem "~" foram observados diretamente nas fontes citadas.)

---

## 9. Shortlist recomendada

### Rota A (fork — completo logo)
| Peça | Escolha | Motivo |
|---|---|---|
| Base | **Mihon** (`mihonapp/mihon`, Apache 2.0) | Leitor completo e ativo; forkar dá o app pronto e o trabalho vira personalização |
| Player de anime | Media3 (já vem no Mihon? não — o Mihon é só mangá; o player seria o Media3, como no Otaku Life) | Leve, legendas nativas, Apache 2.0 |

### Rota B (do zero — recomendada para o app teste)
| Peça | Escolha | Repo | Licença | Motivo |
|---|---|---|---|---|
| UI base | Compose + Material 3 | AndroidX | Apache 2.0 | Padrão atual, o Otaku Life já usa |
| Imagens | **Coil 3** | https://github.com/coil-kt/coil | Apache 2.0 | Kotlin-first, Compose nativo, leve |
| Leitor/zoom | **Telephoto** | https://github.com/saket/telephoto | Apache 2.0 | Zoom + subsampling prontos, integra com Coil 3 |
| Player | **Media3 ExoPlayer** | https://github.com/androidx/media | Apache 2.0 | HLS, qualidades, legendas; leve |
| Player alternativo (opcional) | libmpv (`io.github.midasvo:libmpv`) | https://github.com/midasvo/libmpv-android | **GPL-3.0** | Só se quiser ASS/fansub e player estilo Aniyomi — ver riscos |
| Animações | **Lottie** | https://github.com/airbnb/lottie-android | Apache 2.0 | Animações bonitas com pouco peso |
| Banco | **Room** | AndroidX | Apache 2.0 | Padrão, o Otaku Life já usa |
| Preferências | **DataStore** | AndroidX | Apache 2.0 | Substituto moderno do SharedPreferences |
| Downloads | **Fetch** (+ WorkManager p/ segundo plano) | https://github.com/tonyofrancis/Fetch | Apache 2.0 | Pausa/retomar e progresso; WorkManager p/ agendamento |
| Backup | **kotlinx-serialization** (JSON, formato `.tachibk`) | https://github.com/Kotlin/kotlinx.serialization | Apache 2.0 | Permite importar os backups que ele já tem no Komikku/Mihon |
| FFmpeg (só se precisar) | **ffmpegkit-maintained** (binários) ou FFmpegKitNext (compilar) | https://github.com/ffmpegkit-maintained/ffmpeg / https://github.com/arthenica/ffmpeg-kit-next | LGPL v3.0 (pacotes min) / GPL (full) | Só para conversão/extração; o player não precisa |

### Tamanho total estimado com a shortlist (Rota B)
- **Sem mpv/FFmpeg, só a shortlist + assets caprichados:** ~30–50 MB (universal) — bonito e completo, mas longe dos 100 MB.
- **Com libmpv (universal, 4 ABIs):** ~110–150 MB — **bate a meta do usuário**, e o peso é todo `.so` do player.
- **Com FFmpeg `min` LGPL (universal, 4 ABIs) no lugar do mpv:** ~90–120 MB — também bate perto da meta.
- **Com libmpv + FFmpeg juntos:** ~180–250 MB — passa da meta e é redundante (o mpv já inclui FFmpeg dentro).
- **Por aparelho (o que ele realmente baixa/instala):** ~50–70 MB com libmpv; ~25–35 MB sem ele. O número "100–150 MB" é o do arquivo universal.

---

## 10. Riscos e observações

1. **GPL é o maior risco.** libmpv e FFmpeg `full` são GPL: distribuir o APK com eles **obriga a oferecer o código-fonte** correspondente (e, no caso do libmpv, o app inteiro vira GPL na prática). Se o app teste for publicado no GitHub como open-source GPL, tudo certo. Se a ideia for manter o código fechado, **não usar libmpv nem FFmpeg full** — ficar no Media3 + FFmpeg LGPL (`min`).
2. **Projetos mortos não entram:** Tachiyomi original (apagado), Aniyomi (arquivado), Kotatsu (arquivado), ffmpeg-kit (aposentado), PRDownloader (parado). Usar qualquer um deles como base é herdar código sem manutenção.
3. **FFmpegKitNext é source-only.** Não há binário pronto: precisa compilar com Nix. O fork `ffmpegkit-maintained` resolve isso com binários no Maven Central, mas é um fork comunitário — acompanhar se continua ativo.
4. **Fork do Mihon ≠ app pequeno.** O Mihon sozinho já tem ~68 MB de APK; forkar e somar mpv passa fácil dos 150 MB universais. E mesclar atualizações do upstream dá trabalho contínuo.
5. **Tamanho grande não é qualidade.** Um APK de 120 MB com `.so` para 4 arquiteturas entrega ao usuário ~30 MB úteis de player + o resto descartado na instalação. Se o objetivo for impressionar pelo tamanho, tudo bem — mas vale saber que o usuário final não ganha nada com os outros 90 MB.
6. **16 KB page size (Android 15+):** bibliotecas nativas antigas podem não rodar em aparelhos novos; FFmpegKitNext v6.1.0+ já traz suporte. Verificar isso ao escolher binários de FFmpeg/libmpv.
7. **Nome/pacote:** o app teste precisa de pacote diferente do Otaku Life (`com.multifontes.leitor`) e de nome diferente ("Otaku Life Teste"), senão instala por cima do outro. Mesmo keystore pode ser reutilizada, mas o ideal é uma keystore separada para não misturar as assinaturas.
8. **Fontes das fontes (conteúdo):** as bibliotecas acima são só o app. As fontes de mangá/anime continuam sendo as mesmas do projeto atual (MangaFlix, Manhastro, AnimeFire) — nenhuma biblioteca resolve conteúdo.

---

## 11. Fontes (todas verificadas nesta pesquisa, 15/12/2026)
- Mihon: https://github.com/mihonapp/mihon (Apache 2.0, v0.21.3, ~68 MB)
- Komikku: https://github.com/komikku-app/komikku (Apache 2.0, ativo, ~5,1k stars)
- TachiyomiJ2K: https://github.com/Jays2Kings/tachiyomiJ2K (Apache 2.0, v1.8.1)
- Aniyomi: https://github.com/aniyomiorg/aniyomi (Apache 2.0, arquivado; APK ~80 MB)
- Tadami: https://github.com/andarcanum/Tadami-Aniyomi-fork (Apache 2.0, ativo)
- Telephoto: https://github.com/saket/telephoto (Apache 2.0, v0.19.0)
- Media3: https://github.com/androidx/media (Apache 2.0, v1.11.0)
- Coil: https://github.com/coil-kt/coil (Apache 2.0)
- Glide: https://github.com/bumptech/glide (BSD-2-Clause)
- Lottie: https://github.com/airbnb/lottie-android (Apache 2.0, v6.7.1)
- Fetch: https://github.com/tonyofrancis/Fetch (Apache 2.0, v3.5.0)
- PRDownloader: https://github.com/amitshekhariitbhu/PRDownloader (licença não confirmada; parado)
- mpv-android: https://github.com/mpv-android/mpv-android (MIT; não é biblioteca; APK ~117 MB)
- libmpv (midasvo): https://midasvo.nl/libmpv-android/ (GPL-3.0)
- ffmpeg-kit: https://github.com/arthenica/ffmpeg-kit (aposentado jan/2025)
- FFmpegKitNext: https://github.com/arthenica/ffmpeg-kit-next (LGPL v3.0, source-only, v9.0.2)
- ffmpegkit-maintained: https://github.com/ffmpegkit-maintained/ffmpeg (binários, v8.1.7)
- kotlinx-serialization: https://github.com/Kotlin/kotlinx.serialization (Apache 2.0)
- Comparativo de leitores (nov/2026, com status de arquivamento): https://easemic.com/guides/android-manga-reader-comparison/
- Auditoria de tamanho (app 145 MB): https://freedium-mirror.cfd/https://medium.com/android-alchemy/how-we-reduced-our-android-app-size-by-60-without-losing-features-c50babfc6325
- O que pesa no APK: https://droidkit.co/guides/apk-size/
