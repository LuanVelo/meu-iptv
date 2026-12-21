package app.meuiptv.core.xmltv

import app.meuiptv.core.model.MediaItem

/**
 * Liga canais da lista aos canais do EPG. Cada lista e cada EPG usam ids diferentes
 * (ex.: iptv-org "GloboNews.br@SD" × epgshare "São.Paulo/SP..GloboNews.HD.³.br"),
 * então o casamento é feito em três níveis:
 *  1. tvg-id exato;
 *  2. tvg-id sem o sufixo de feed ("@SD", "@HD");
 *  3. chave de nome normalizada (sem acento, região "Cidade/UF", qualidade, "(Brazil)", espaços).
 * Medido em 2026-12-20: lista BR do iptv-org × epgshare BR1 → 0 por id, 60 de 410 por nome.
 */
class EpgMatcher(channelNames: Map<String, List<String>>) {
    private val ids: Set<String> = channelNames.keys
    private val byBareId = HashMap<String, String>()
    private val byName = HashMap<String, String>()

    init {
        for ((id, names) in channelNames) {
            byBareId.putIfAbsent(bareId(id), id)
            for (n in names) nameKey(n).takeIf { it.isNotEmpty() }?.let { byName.putIfAbsent(it, id) }
        }
    }

    /** Devolve o id do canal no EPG, ou null. */
    fun match(item: MediaItem): String? {
        item.epgChannelId?.let { tvg ->
            if (tvg in ids) return tvg
            byBareId[bareId(tvg)]?.let { return it }
        }
        return byName[nameKey(item.name)]
    }

    companion object {
        private val REGION = Regex("""^.{2,40}?/[a-z]{2}\s+""")
        private val BRACKETS = Regex("""\(.*?\)|\[.*?]""")
        private val NON_ALNUM = Regex("""[^a-z0-9+&!]""")
        private val MARKS = Regex("\\p{Mn}+")
        private val NOISE = setOf("hd", "sd", "fhd", "uhd", "4k", "h265", "br", "brasil", "brazil", "tv")

        fun bareId(id: String): String = id.substringBefore('@').lowercase()

        fun nameKey(name: String): String {
            val s = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
                .replace(MARKS, "")
                .lowercase()
                .replace(REGION, "")
                .replace(BRACKETS, " ")
                .replace(NON_ALNUM, " ")
            return s.split(' ').filter { it.isNotEmpty() && it !in NOISE }.joinToString("")
        }
    }
}
