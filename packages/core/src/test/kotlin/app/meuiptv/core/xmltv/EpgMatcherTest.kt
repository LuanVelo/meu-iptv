package app.meuiptv.core.xmltv

import app.meuiptv.core.model.Kind
import app.meuiptv.core.model.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpgMatcherTest {
    // Nomes reais do epgshare01 BR1 (2026-12-20)
    private val matcher = EpgMatcher(
        mapOf(
            "São.Paulo/SP..GloboNews.HD.³.br" to listOf("São Paulo/SP  GloboNews HD ³"),
            "São.Paulo/SP..Band.News.HD.br" to listOf("São Paulo/SP  Band News HD"),
            "ESPN.br" to listOf("ESPN"),
            "Exato.br" to listOf("Canal Exato"),
            "Feed.br" to listOf("Feed"),
        )
    )

    private fun item(name: String, tvg: String? = null) =
        MediaItem(id = name, kind = Kind.LIVE, name = name, categoryId = "", epgChannelId = tvg)

    @Test fun exactIdWins() = assertEquals("Exato.br", matcher.match(item("Outro nome", "Exato.br")))
    @Test fun idWithoutFeedSuffix() = assertEquals("Feed.br", matcher.match(item("x", "Feed.br@SD")))
    @Test fun byNameIgnoringRegionQualityAndCountry() {
        assertEquals("São.Paulo/SP..GloboNews.HD.³.br", matcher.match(item("GloboNews", "GloboNews.br@SD")))
        assertEquals("São.Paulo/SP..Band.News.HD.br", matcher.match(item("BandNews")))
        assertEquals("ESPN.br", matcher.match(item("ESPN (Brazil) HD")))
    }
    @Test fun noFalseMatch() = assertNull(matcher.match(item("ESPN 4")))
}
