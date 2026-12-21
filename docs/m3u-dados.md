# O que uma lista M3U entrega (e o que a UI pode mostrar)

Análise de 3 listas públicas reais em 2026-12-20:
`iptv-org/countries/br.m3u` (410 itens), `Free-TV/playlist.m3u8` (2.202) e `iptv-org/index.m3u` (11.525).

## Formato

```
#EXTM3U x-tvg-url="https://.../epg.xml.gz"                       ← cabeçalho (às vezes traz o EPG)
#EXTINF:-1 tvg-id="AgroBrasilTV.br@SD" tvg-chno="12" tvg-logo="https://..." group-title="Education;Outdoor" http-referrer="https://...",AgroBrasil TV (720p) [Not 24/7]
#EXTVLCOPT:http-user-agent=Mozilla/5.0 ...                          ← cabeçalho HTTP exigido pelo stream
http://45.162.230.234:1935/agrobrasiltv/playlist.m3u8                ← URL do stream
```

## Campos e cobertura

| Campo | Onde | Cobertura | Vira na UI |
|---|---|---|---|
| Nome | depois da vírgula | 100% | Título (limpo, sem "(720p)" e "[...]") |
| `group-title` | atributo | 100% | Categorias/chips. Pode ter várias separadas por `;` (5–8%) |
| `tvg-logo` | atributo | 96–99% | Logo do canal. **É logo, não pôster**: costuma ser largo, transparente, de tamanho variado |
| `tvg-id` | atributo | 74–100% | Liga ao EPG. Formato iptv-org: `Nome.pais@feed` |
| `tvg-chno` | atributo | 0–74% | Número do canal (digitar no controle) |
| `tvg-name`, `tvg-country` | atributo | só algumas listas | Nome alternativo, país |
| Qualidade `(720p)` | dentro do nome | 4–79% | Selo de qualidade |
| `[Not 24/7]`, `[Geo-blocked]` | dentro do nome | até 11% | Aviso ("pode estar fora do ar") |
| `http-user-agent`, `http-referrer`, `#EXTVLCOPT` | atributo/diretiva | 3–7% | Não aparece: vai para o player. **Sem isso o canal dá 403** |
| `x-tvg-url` | cabeçalho | algumas listas | URL do EPG descoberta automaticamente |

Formatos de stream: HLS `.m3u8` (≈90%), sem extensão (2–8%), DASH `.mpd` (≈1%), `.php`, `.ts`, áudio.

## O que o M3U NÃO entrega

- Sinopse, elenco, ano, nota, duração.
- Pôster vertical e imagem de fundo (backdrop).
- Estrutura de série (temporadas/episódios): no máximo um nome com `S01E02`.
- Programação: vem de outro arquivo (XMLTV), ligado pelo `tvg-id`.

O **Xtream** entrega tudo isso (`get_vod_info`, `get_series_info`, `get_short_epg`). Por isso ele é a fonte preferencial.

## Armadilhas encontradas

1. **"Movies" e "Series" em `group-title` são gêneros de canais ao vivo** (≈10% da lista BR). Classificar pelo grupo transformava canais em filmes. Regra atual: a URL decide (`/movie/`, `/series/`, `.mp4/.mkv`); do grupo, só "VOD..." conta.
2. `Undefined` aparece como grupo em 12–13% das listas iptv-org: mostrar como "Outros".
3. O mesmo nome pode se repetir (qualidades diferentes): IDs ganham sufixo `#2`.
4. Logos quebrados são comuns: sempre ter um fallback (inicial do nome sobre fundo neutro).

## Consequências para a UI (estilo Apple TV)

- **Ao vivo funciona bem só com M3U**: logo, nome, categoria e, com EPG, "agora/próximo".
- **Filmes e séries vindos de M3U ficam pobres**: sem pôster nem sinopse, o hero e as prateleiras precisam de um modo "degradado":
  - pôster → logo centralizado num cartão com fundo gerado (cor média do logo ou gradiente neutro);
  - hero → nome grande + categoria, sem sinopse;
  - séries → agrupar por nome com `SxxEyy` quando houver.
- Com **Xtream**, o hero e as prateleiras usam pôster, backdrop, sinopse e nota de verdade.
- O componente de cartão precisa aceitar as duas proporções: **logo 16:9 com padding** e **pôster 2:3**.
