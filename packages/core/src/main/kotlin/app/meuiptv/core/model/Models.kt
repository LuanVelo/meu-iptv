package app.meuiptv.core.model

enum class Kind { LIVE, MOVIE, SERIES }

/** Item normalizado, venha de M3U ou Xtream. `id` é estável entre recargas da lista. */
data class MediaItem(
    val id: String,
    val kind: Kind,
    /** Nome limpo para a UI (sem "(720p)", "[Not 24/7]" etc.). */
    val name: String,
    /** Categoria principal (a primeira). */
    val categoryId: String,
    /** Todas as categorias: no M3U um canal pode estar em várias ("News;General"). */
    val categories: List<String> = listOf(categoryId),
    val logo: String? = null,
    /** Qualidade declarada no nome, ex.: "720p". */
    val quality: String? = null,
    /** Avisos declarados no nome, ex.: "Not 24/7", "Geo-blocked". */
    val tags: List<String> = emptyList(),
    /** Número do canal (tvg-chno) para digitar no controle. */
    val channelNumber: Int? = null,
    /** Cabeçalhos HTTP exigidos pelo stream (User-Agent, Referer). Sem eles, muitos dão 403. */
    val headers: Map<String, String> = emptyMap(),
    val streamUrl: String? = null,
    /** URL alternativa (ex.: `.ts` quando o `.m3u8` falha). */
    val fallbackUrl: String? = null,
    /** Liga ao EPG (tvg-id no M3U, epg_channel_id no Xtream). */
    val epgChannelId: String? = null,
    /** Id no provedor Xtream (stream_id ou series_id). */
    val remoteId: Long? = null,
    val rating: String? = null,
    val plot: String? = null,
    val hasArchive: Boolean = false,
    /** Ano (Xtream ou tirado do nome "Filme (2020)"). */
    val year: Int? = null,
    /** Para episódios vindos de M3U ("Show S01E02"): nome da série, temporada e episódio. */
    val seriesTitle: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    /** Pôster vertical e fundo: só fontes ricas (Xtream) preenchem. A UI escolhe o visual pelo que existe. */
    val poster: String? = null,
    val backdrop: String? = null,
)

data class Category(val id: String, val name: String, val kind: Kind, val count: Int)

data class Programme(
    val channelId: String,
    val startMs: Long,
    val endMs: Long,
    val title: String,
    val description: String = "",
)

data class Catalog(
    val items: List<MediaItem>,
    val categories: List<Category>,
) {
    fun ofKind(kind: Kind) = items.filter { it.kind == kind }

    companion object {
        fun of(items: List<MediaItem>, categoryNames: Map<String, String> = emptyMap()): Catalog {
            val counts = HashMap<Pair<Kind, String>, Int>()
            for (it in items) for (c in it.categories) counts.merge(it.kind to c, 1, Int::plus)
            val cats = counts.map { (key, n) ->
                Category(id = key.second, name = categoryNames[key.second] ?: key.second, kind = key.first, count = n)
            }
            return Catalog(items, cats)
        }
    }
}
