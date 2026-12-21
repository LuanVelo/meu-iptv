package app.meuiptv.core.search

import org.junit.Assert.assertEquals
import org.junit.Test

class TextNormalizerTest {
    @Test fun removesAccentsCaseAndExtraSpaces() {
        assertEquals("sao paulo noticias", TextNormalizer.normalize("  São   Paulo NOTÍCIAS "))
        assertEquals("acao", TextNormalizer.normalize("Ação"))
    }
}
