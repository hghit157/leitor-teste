# Extensão de exemplo (v1) — só documentação

Isto NÃO é um módulo do projeto: não tem `build.gradle`, não entra
em `settings.gradle.kts` e não é compilado. É só o exemplo de como
uma extensão v1 declara a fonte dela.

- `AndroidManifest.xml` — o manifest completo de exemplo (Service +
  intent-filter `com.multifontes.leitor.teste.EXTENSION_SOURCE` +
  meta-data `ext_*`). Trocar os valores de exemplo pelos reais.
- Formato completo, contrato JSON e como testar:
  `../docs/extensions-v1.md`.

**Não há APK de exemplo publicado.** Para testar é preciso construir
um APK a partir deste exemplo (ou apontar o manifesto para uma API
real que siga o contrato) e instalá-lo no aparelho.

Próxima fonte da fila: **Vegitoons** — falta confirmar a base real
da API dela antes de preencher o `ext_base_url` (não inventar URL).
