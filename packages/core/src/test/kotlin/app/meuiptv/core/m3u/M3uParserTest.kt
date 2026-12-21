package app.meuiptv.core.m3u

import app.meuiptv.core.model.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uParserTest {
    private val sample = """
        #EXTM3U
        #EXTINF:-1 tvg-id="globo.br" tvg-name="Globo" tvg-logo="http://x/globo.png" group-title="Abertos",Globo HD
        http://srv/live/1.m3u8
        #EXTINF:-1 tvg-id="" group-title="Filmes",Um Filme, com vírgula (2020)
        http://srv/movie/u/p/2.mkv
        #EXTINF:-1,Sem atributos
        #EXTGRP:Notícias
        http://srv/3.ts
        #EXTINF:-1 group-title="Séries",Episódio
        http://srv/series/u/p/4.mp4
    """.trimIndent()

    @Test fun parsesAttributesAndName() {
        val items = M3uParser.parse(sample)
        assertEquals(4, items.size)
        val globo = items[0]
        assertEquals("Globo HD", globo.name)
        assertEquals("globo.br", globo.epgChannelId)
        assertEquals("http://x/globo.png", globo.logo)
        assertEquals("Abertos", globo.categoryId)
        assertEquals(Kind.LIVE, globo.kind)
    }

    @Test fun nameMayContainCommas() {
        val movie = M3uParser.parse(sample)[1]
        assertEquals("Um Filme, com vírgula", movie.name)
        assertEquals(2020, movie.year)
        assertNull(movie.epgChannelId)
        assertEquals(Kind.MOVIE, movie.kind)
    }

    @Test fun extgrpOverridesGroup() {
        assertEquals("Notícias", M3uParser.parse(sample)[2].categoryId)
    }

    @Test fun classifiesSeries() {
        assertEquals(Kind.SERIES, M3uParser.parse(sample)[3].kind)
    }

    @Test fun idsAreStableAndUnique() {
        val dup = "#EXTM3U\n#EXTINF:-1,Canal\nhttp://a?token=1\n#EXTINF:-1,Canal\nhttp://b\n"
        val a = M3uParser.parse(dup)
        assertEquals(listOf("m:|Canal", "m:|Canal#2"), a.map { it.id })
        // Trocar o token da URL não muda o id.
        val b = M3uParser.parse(dup.replace("token=1", "token=2"))
        assertEquals(a.map { it.id }, b.map { it.id })
    }

    // Casos tirados de listas reais (iptv-org / Free-TV), ver docs/m3u-dados.md
    @Test fun genreGroupsDoNotMakeLiveChannelsVod() {
        val l = M3uParser.parse(
            "#EXTM3U\n" +
                "#EXTINF:-1 tvg-id=\"A.br@SD\" group-title=\"Movies\",Adrenalina Pura TV Brazil\nhttps://x/a.m3u8\n" +
                "#EXTINF:-1 group-title=\"Series\",Canal de Séries\nhttp://79.127.238.228:14551\n" +
                "#EXTINF:-1 group-title=\"VOD Italy\",Um filme\nhttps://x/play.php?id=3\n" +
                "#EXTINF:-1 group-title=\"Séries\",Show S01E02\nhttp://x/show.mkv\n"
        )
        assertEquals(listOf(Kind.LIVE, Kind.LIVE, Kind.MOVIE, Kind.SERIES), l.map { it.kind })
    }

    @Test fun cleansNameAndExtractsQualityAndTags() {
        val it = M3uParser.parse("#EXTINF:-1,AgroBrasil TV (720p) [Not 24/7;Geo-blocked]\nhttp://x/1.m3u8\n").single()
        assertEquals("AgroBrasil TV", it.name)
        assertEquals("720p", it.quality)
        assertEquals(listOf("Not 24/7", "Geo-blocked"), it.tags)
    }

    @Test fun multipleCategories() {
        val it = M3uParser.parse("#EXTINF:-1 group-title=\"Entertainment;General;Movies\",X\nhttp://x/1.m3u8\n").single()
        assertEquals("Entertainment", it.categoryId)
        assertEquals(listOf("Entertainment", "General", "Movies"), it.categories)
    }

    @Test fun headersFromAttributesAndVlcOpt() {
        val it = M3uParser.parse(
            "#EXTINF:-1 http-referrer=\"https://site/\",X\n#EXTVLCOPT:http-user-agent=Mozilla/5.0 (X11)\nhttp://x/1.m3u8\n"
        ).single()
        assertEquals(mapOf("Referer" to "https://site/", "User-Agent" to "Mozilla/5.0 (X11)"), it.headers)
    }

    @Test fun headerEpgUrlAndChannelNumber() {
        var header: M3uHeader? = null
        val it = M3uParser.parse(
            "#EXTM3U x-tvg-url=\"https://a/epg.xml.gz,https://b/epg.xml\"\n#EXTINF:-1 tvg-chno=\"12\" tvg-name=\"Rai 1\",\nhttp://x/1.m3u8\n".lineSequence()
        ) { header = it }.single()
        assertEquals(listOf("https://a/epg.xml.gz", "https://b/epg.xml"), header!!.epgUrls)
        assertEquals(12, it.channelNumber)
        assertEquals("Rai 1", it.name) // nome vazio após a vírgula → tvg-name
    }

    @Test fun handlesCrlfAndLargeLists() {
        val big = buildString {
            append("#EXTM3U\r\n")
            repeat(50_000) { append("#EXTINF:-1 group-title=\"G${it % 50}\",Canal $it\r\nhttp://s/$it.ts\r\n") }
        }
        val items = M3uParser.parse(big.lineSequence()).toList()
        assertEquals(50_000, items.size)
        assertEquals("Canal 49999", items.last().name)
    }
}
