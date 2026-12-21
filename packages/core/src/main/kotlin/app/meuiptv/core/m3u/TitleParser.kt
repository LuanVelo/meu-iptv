package app.meuiptv.core.m3u

/** Extrai o que dá do nome quando a fonte (M3U) não traz metadados. */
object TitleParser {
    data class Info(val title: String, val year: Int?, val seriesTitle: String?, val season: Int?, val episode: Int?)

    private val EPISODE = Regex("""^(.*?)[\s._-]*S(\d{1,2})\s*E(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val YEAR = Regex("""[\s(\[]((?:19|20)\d{2})[)\]]?\s*$""")

    fun parse(name: String): Info {
        val ep = EPISODE.find(name)
        val yearMatch = YEAR.find(name)
        val year = yearMatch?.groupValues?.get(1)?.toInt()
        val title = if (yearMatch != null && ep == null) name.substring(0, yearMatch.range.first).trim().trimEnd('-', '–', ':') .trim() else name
        return Info(
            title = title.ifEmpty { name },
            year = year,
            seriesTitle = ep?.groupValues?.get(1)?.trim()?.trimEnd('-', '–', ':')?.trim()?.takeIf { it.isNotEmpty() },
            season = ep?.groupValues?.get(2)?.toInt(),
            episode = ep?.groupValues?.get(3)?.toInt(),
        )
    }
}
