# Extensões v1 — Otaku Life Teste 1.5.0

Formato PRÓPRIO do Otaku Life Teste. **Não é compatível com o
extensions-lib do Mihon/Tachiyomi nem com extensões do Komikku**:
o host nunca executa código da extensão. A extensão é um APK
instalado que só DECLARA uma fonte de API genérica; o host lê a
declaração e fala com a API por HTTP, com o seu próprio OkHttp.

## O que a v1 faz — e o que não faz

Faz: descobrir APKs de extensão instalados, ativar/desativar cada
um, e listar/buscar/detalhar/ler capítulos de mangá/manhwa das
fontes ativas junto às embutidas (MangaFlix, Manhastro).

Não faz: executar código da extensão (sem ClassLoader, sem
extensions-lib); fontes de anime por extensão; download de extensão
a partir de repositório (a lista de repositórios é só guardada, a
instalação é manual pelo instalador do sistema); login, token ou
qualquer credencial na extensão; conteúdo +18 (filtrado no host,
a extensão não consegue contornar).

## 1. O APK da extensão

Um APK Android normal (qualquer `applicationId`, `minSdk` à escolha
do autor). O único requisito é declarar, no `AndroidManifest.xml`,
um `<service>` (não precisa de código — pode ser um Service vazio)
com:

```xml
<service
    android:name=".ExtensionSourceService"
    android:exported="true">
    <intent-filter>
        <action android:name="com.multifontes.leitor.teste.EXTENSION_SOURCE" />
    </intent-filter>
    <meta-data android:name="ext_id" android:value="vegitoons" />
    <meta-data android:name="ext_name" android:value="Vegitoons" />
    <meta-data android:name="ext_language" android:value="pt-BR" />
    <meta-data android:name="ext_version" android:value="1.0" />
    <meta-data android:name="ext_version_code" android:value="1" />
    <meta-data android:name="ext_type" android:value="MANGA_API" />
    <meta-data android:name="ext_base_url" android:value="https://api.exemplo.com/v1" />
    <!-- endpoints opcionais (estes são os defaults; omitir = usar o default) -->
    <meta-data android:name="ext_popular" android:value="/popular" />
    <meta-data android:name="ext_latest" android:value="/latest" />
    <meta-data android:name="ext_search" android:value="/search" />
    <meta-data android:name="ext_details" android:value="/details/{id}" />
    <meta-data android:name="ext_pages" android:value="/pages/{chapterId}" />
</service>
```

Exemplo completo em `../extensao-exemplo/AndroidManifest.xml`
(só documentação — não é um módulo do projeto, não entra no build).

Campos obrigatórios: `ext_id` (único, minúsculas, sem espaços),
`ext_name` (nome a mostrar), `ext_base_url` (sem `/` no fim).
Opcionais com default: `ext_language` (`pt-BR`), `ext_version`
(`1.0`), `ext_version_code` (`1`), `ext_type` (sempre `MANGA_API`
nesta v1 — outro valor faz a extensão ser ignorada), e os cinco
caminhos de endpoint (defaults na tabela acima).

O `android:exported="true"` é obrigatório: sem ele o host não vê
o Service. O host descobre com
`PackageManager.queryIntentServices` + `GET_META_DATA`, visibilidade
dada pelo bloco `<queries>` no manifest do host — sem a permissão
`QUERY_ALL_PACKAGES`.

## 2. Contrato JSON da API genérica

Base: o `baseUrl` do manifesto. Todas as respostas são JSON, sem
login. Os caminhos abaixo são os defaults; valem os declarados no
manifesto quando forem diferentes.

| Método | Endpoint | Resposta |
|---|---|---|
| `GET` | `{baseUrl}/popular` | `{ "works": [Work, ...] }` |
| `GET` | `{baseUrl}/latest` | `{ "works": [Work, ...] }` |
| `GET` | `{baseUrl}/search?q={texto}` | `{ "works": [Work, ...] }` |
| `GET` | `{baseUrl}/details/{id}` | `{ "work": Work, "chapters": [Chapter, ...] }` |
| `GET` | `{baseUrl}/pages/{chapterId}` | `{ "pages": ["https://...", ...] }` |

```jsonc
// Work
{
  "id": "12345",            // id remoto (string); o host prefixa "<ext_id>::"
  "title": "Nome da obra",
  "coverUrl": "https://.../capa.jpg",   // opcional (null = sem capa)
  "description": "Sinopse...",          // opcional
  "genres": ["Ação", "Aventura"],       // opcional
  "status": "Em andamento",             // opcional
  "totalChapters": 42,                  // opcional, 0 = desconhecido
  "isAdult": false                      // opcional, false = seguro
}
// Chapter
{ "id": "987", "number": 12, "name": "Capítulo 12" }
//   "number" pode ser decimal (ex. 12.5); "name" é opcional.
```

Notas:

- Em `/details/{id}` aceita-se também `{ "works": [Work] }` com um
  só elemento em vez de `"work"` (tolerância do host; o contrato é
  `"work"`).
- `isAdult: true` faz a obra sumir das listas e bloqueia os
  detalhes — o filtro é do host. Uma extensão que marque tudo como
  `false` e sirva +18 na mesma está a violar o contrato; o host não
  tem como detetar isso sem ler o conteúdo.
- Campos desconhecidos são ignorados (`ignoreUnknownKeys = true`).
- Falha de rede/HTTP nas listas devolve lista vazia no host; em
  detalhes/páginas, erro com retry. O host usa o mesmo User-Agent
  de navegador das fontes embutidas.

## 3. Como testar (sem APK de exemplo publicado)

**Não há APK de exemplo publicado.** Para testar, é preciso
construir um APK de extensão a partir do exemplo (secção 1) ou
apontar o manifesto para uma API real que siga o contrato da
secção 2. Passos no aparelho:

1. Instalar o APK da extensão (abrir o APK no instalador do sistema).
2. No Otaku Life Teste, abrir a tela de extensões (UI da 1.5.0),
   confirmar que a extensão aparece como instalada e ativá-la.
3. A UI chama `ExtensionRegistry.refresh(context)`; a partir daí,
   Buscar/Início incluem a fonte nova (embutidas primeiro).
4. Desativar volta a esconder a fonte; desinstalar o APK faz a
   extensão sumir da lista (o host só descobre o instalado).

Sem extensão instalada, nada muda no app: as embutidas funcionam
como antes.

## 4. Próxima fonte da fila: Vegitoons

A Vegitoons é a próxima fonte pedida para a fila. Para a trazer
como extensão v1, basta preencher o manifesto de exemplo com:

- `ext_id`: `vegitoons`
- `ext_name`: `Vegitoons`
- `ext_base_url`: a base da API da Vegitoons (POR PREENCHER — a
  base real ainda não foi verificada; não inventar uma URL)
- endpoints: os cinco defaults, ou os caminhos reais da API quando
  forem conhecidos

Enquanto a base real não for confirmada, a Vegitoons NÃO entra
como fonte — nem embutida nem extensão. O trabalho de confirmar a
base e os endpoints é pesquisa, não código desta v1.

## 5. Limites conhecidos da v1

- Descoberta depende dos meta-data chegarem com `GET_META_DATA`;
  se uma ROM não os devolver, a extensão não aparece (o host não
  inventa manifesto).
- Sem FileProvider: instalar é a partir de um Uri `content://`
  (ex. do seletor de ficheiros do sistema). Instalar a partir de
  um ficheiro interno do app exige declarar o FileProvider.
- `textContent` (capítulos de novel só-texto) não existe nas
  extensões v1; capítulos de texto caem para `pages()` (lista
  vazia = sem conteúdo).
- Sem datas nos capítulos (`dateMillis = 0`); sem paginação
  (`page` é ignorado — a API devolve a lista toda).
- O mapa de fontes ativas vive em memória: a UI tem de chamar
  `ExtensionRegistry.refresh(context)` ao arrancar e após
  ativar/desativar/instalar/desinstalar.
