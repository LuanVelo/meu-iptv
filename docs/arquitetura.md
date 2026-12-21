# Arquitetura

## Visão geral

```
apps/android-tv  ──usa──▶  packages/core
  UI (Compose TV)            models · m3u · xmltv · xtream · search
  player (Media3)            interface HttpClient (sem implementação)
  data (OkHttp, prefs)
```

- **`packages/core`** é Kotlin puro (JVM). Não importa `android.*` nem `androidx.*`. Toda a lógica que um dia vai para Samsung/LG mora aqui.
- **`apps/android-tv`** liga o core ao Android: implementa `HttpClient` com OkHttp, toca vídeo com Media3 e desenha a UI com Compose for TV.

## Decisões

| Decisão | Motivo |
|---|---|
| App nativo (Kotlin) em vez de web | Player nativo toca MKV/HEVC/AC3; sem CORS nem mixed content; foco e rolagem nativos |
| `core` sem Android | Reaproveitar a lógica numa versão web (Kotlin Multiplatform → JS) para Tizen/webOS |
| Parse em streaming | Listas de 50 mil+ itens sem carregar o arquivo inteiro na memória |
| `PlayerEngine` | A UI não depende do ExoPlayer; permite trocar/estender o player |
| Um único `OkHttpClient` | Compartilha conexões entre API, listas, imagens e vídeo |
| IDs estáveis | Xtream: `x:l:{stream_id}`; M3U: `m:{tvg-id}|{nome}` (tokens na URL mudam) |

## Fontes

`core/source`: `CatalogSource` → `SourceSnapshot` (itens + URLs de EPG). Hoje só `M3uSource`; `XtreamSource` entra depois com o mesmo contrato.
A UI escolhe o visual pelos dados presentes (pôster, sinopse), nunca pela fonte.

EPG da lista: se o cabeçalho `x-tvg-url` indicar até 3 guias, usa; se indicar mais (Free-TV indica ~100), ignora e pede um guia em Ajustes.

## Dados (Room, `apps/android-tv/data/db`)

| Tabela | Tipo | Recarga da lista apaga? |
|---|---|---|
| `items`, `item_categories`, `categories` | catálogo | sim (troca atômica numa transação) |
| `programmes` | EPG, janela agora−1h … +12h | sim |
| `favorites`, `progress`, `meta` | usuário | **nunca** |

## Fluxo

1. App abre → `CatalogRepository` lê do banco (sem rede) → tela pronta.
2. Se a última sincronização tem mais de 6 h: baixa a lista (streaming) → troca o catálogo → baixa o EPG → `EpgMatcher` casa canais (id exato → id sem `@feed` → nome normalizado) → grava a programação.
3. A lista usa Paging 3 (Room `PagingSource`); "agora" vem de uma consulta única por minuto, não uma por linha.
4. OK abre o player por cima da lista (a lista mantém rolagem e foco); CH+/CH− anda na ordem da categoria atual.

## Pendente

- `XtreamSource` e credenciais criptografadas.
- WorkManager para sincronizar com o app fechado.
- Busca na UI (o DAO já tem `pageSearch`).
