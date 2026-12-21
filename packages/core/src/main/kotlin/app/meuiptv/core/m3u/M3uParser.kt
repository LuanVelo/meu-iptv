package app.meuiptv.core.m3u

import app.meuiptv.core.model.Kind
import app.meuiptv.core.model.MediaItem

/** Dados do cabeçalho `#EXTM3U`. `epgUrls` vem de `x-tvg-url`/`url-tvg` (pode ter várias, separadas por vírgula). */
data class M3uHeader(val epgUrls: List<String>)

/**
 * Parser M3U em streaming: consome linhas uma a uma (nunca o arquivo inteiro numa String),
 * para aguentar listas de 50 mil+ itens.
 *
 * O que listas reais entregam está documentado em docs/m3u-dados.md.
 */
object M3uParser {
    private val ATTR = Regex("""([\w-]+)="([^"]*)"""")
    private val QUALITY = Regex("""\s*\((\d{3,4}p)\)""", RegexOption.IGNORE_CASE)
    private val TAGS = Regex("""\s*\[([^\]]+)]""")
    const val NO_GROUP = "Sem grupo"

    fun parse(lines: Sequence<String>, onHeader: (M3uHeader) -> Unit = {}): Sequence<MediaItem> = sequence {
        var pending: Pending? = null
        val seen = HashMap<String, Int>()
        for (raw in lines) {
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTM3U", ignoreCase = true) -> onHeader(parseHeader(line))
                line.startsWith("#EXTINF", ignoreCase = true) -> pending = parseExtInf(line)
                line.startsWith("#EXTGRP:", ignoreCase = true) -> pending?.let { p ->
                    line.substring(8).trim().takeIf { it.isNotEmpty() }?.let { p.groups = listOf(it) }
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> pending?.let { parseVlcOpt(line.substring(11), it.headers) }
                line.startsWith("#") -> Unit
                else -> {
                    val p = pending ?: continue
                    pending = null
                    yield(p.toItem(url = line, seen = seen))
                }
            }
        }
    }

    fun parse(text: String): List<MediaItem> = parse(text.lineSequence()).toList()

    private class Pending(
        val name: String,
        val quality: String?,
        val tags: List<String>,
        val logo: String?,
        var groups: List<String>,
        val tvgId: String?,
        val chno: Int?,
        val headers: MutableMap<String, String>,
    ) {
        fun toItem(url: String, seen: HashMap<String, Int>): MediaItem {
            val base = "m:" + (tvgId ?: "") + "|" + name
            val n = seen.merge(base, 1, Int::plus)!!
            val kind = classify(url, groups.first(), name)
            val info = if (kind == Kind.LIVE) null else TitleParser.parse(name)
            return MediaItem(
                id = if (n == 1) base else "$base#$n",
                kind = kind,
                name = info?.title ?: name,
                year = info?.year,
                seriesTitle = info?.seriesTitle,
                season = info?.season,
                episode = info?.episode,
                categoryId = groups.first(),
                categories = groups,
                logo = logo,
                quality = quality,
                tags = tags,
                channelNumber = chno,
                headers = headers.toMap(),
                streamUrl = url,
                epgChannelId = tvgId,
            )
        }
    }

    private fun attrs(s: String): Map<String, String> =
        ATTR.findAll(s).associate { it.groupValues[1].lowercase() to it.groupValues[2] }

    private fun parseHeader(line: String): M3uHeader {
        val a = attrs(line)
        val urls = listOfNotNull(a["x-tvg-url"], a["url-tvg"])
            .flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return M3uHeader(urls)
    }

    private fun parseExtInf(line: String): Pending {
        // Atributos ficam antes da vírgula do nome; procurar só ali evita pegar aspas do nome.
        val comma = findNameComma(line)
        val a = attrs(if (comma >= 0) line.substring(0, comma) else line)
        var name = (if (comma >= 0) line.substring(comma + 1) else "").trim()
            .ifEmpty { a["tvg-name"].orEmpty() }

        val quality = QUALITY.find(name)?.groupValues?.get(1)?.lowercase()
        val tags = TAGS.findAll(name).flatMap { m -> m.groupValues[1].split(';').map { it.trim() } }.filter { it.isNotEmpty() }.toList()
        name = name.replace(QUALITY, "").replace(TAGS, "").trim().ifEmpty { "Sem nome" }

        val headers = HashMap<String, String>()
        a["http-user-agent"]?.takeIf { it.isNotBlank() }?.let { headers["User-Agent"] = it }
        a["http-referrer"]?.takeIf { it.isNotBlank() }?.let { headers["Referer"] = it }

        return Pending(
            name = name,
            quality = quality,
            tags = tags,
            logo = a["tvg-logo"]?.takeIf { it.isNotBlank() },
            groups = a["group-title"]?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?.takeIf { it.isNotEmpty() } ?: listOf(NO_GROUP),
            tvgId = a["tvg-id"]?.takeIf { it.isNotBlank() },
            chno = a["tvg-chno"]?.trim()?.toIntOrNull(),
            headers = headers,
        )
    }

    /** `#EXTVLCOPT:http-user-agent=...` / `#EXTVLCOPT:http-referrer=...` */
    private fun parseVlcOpt(opt: String, headers: MutableMap<String, String>) {
        val eq = opt.indexOf('=')
        if (eq <= 0) return
        val value = opt.substring(eq + 1).trim().takeIf { it.isNotEmpty() } ?: return
        when (opt.substring(0, eq).trim().lowercase()) {
            "http-user-agent" -> headers["User-Agent"] = value
            "http-referrer", "http-referer" -> headers["Referer"] = value
        }
    }

    /** Primeira vírgula fora de aspas (o nome pode conter vírgulas). */
    private fun findNameComma(line: String): Int {
        var inQuotes = false
        for (i in line.indices) {
            when (line[i]) {
                '"' -> inQuotes = !inQuotes
                ',' -> if (!inQuotes) return i
            }
        }
        return -1
    }

    private val MOVIE_EXT = Regex("""\.(mp4|mkv|avi|mov|m4v)(\?|$)""", RegexOption.IGNORE_CASE)
    private val EPISODE = Regex("""\bS\d{1,2}\s*E\d{1,3}\b""", RegexOption.IGNORE_CASE)
    private val VOD_GROUP = Regex("""^\s*vod\b""", RegexOption.IGNORE_CASE)

    /**
     * A URL decide. O grupo NÃO decide sozinho: em listas reais "Movies" e "Series" são gêneros
     * de canais AO VIVO (≈10% da lista BR do iptv-org). Só grupos que começam com "VOD" contam.
     */
    fun classify(url: String, group: String, name: String = ""): Kind {
        val u = url.lowercase()
        return when {
            "/series/" in u -> Kind.SERIES
            "/movie/" in u -> Kind.MOVIE
            MOVIE_EXT.containsMatchIn(u) -> if (EPISODE.containsMatchIn(name)) Kind.SERIES else Kind.MOVIE
            VOD_GROUP.containsMatchIn(group) -> Kind.MOVIE
            else -> Kind.LIVE
        }
    }
}
