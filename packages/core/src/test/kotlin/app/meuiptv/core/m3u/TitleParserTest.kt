package app.meuiptv.core.m3u

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleParserTest {
    @Test fun movieYear() {
        val i = TitleParser.parse("O Auto da Compadecida (2000)")
        assertEquals("O Auto da Compadecida", i.title)
        assertEquals(2000, i.year)
        assertNull(i.season)
    }

    @Test fun episode() {
        val i = TitleParser.parse("Dark S02E05")
        assertEquals("Dark", i.seriesTitle)
        assertEquals(2, i.season)
        assertEquals(5, i.episode)
    }

    @Test fun episodeWithSeparator() {
        val i = TitleParser.parse("The Office - S1 E10 - Christmas")
        assertEquals("The Office", i.seriesTitle)
        assertEquals(10, i.episode)
    }

    @Test fun plainName() {
        val i = TitleParser.parse("Filme qualquer")
        assertEquals("Filme qualquer", i.title)
        assertNull(i.year)
    }
}
