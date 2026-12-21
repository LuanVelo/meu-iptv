package app.meuiptv.core.source

import app.meuiptv.core.net.HttpClient
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream

class M3uSourceTest {
    private fun http(body: String) = object : HttpClient {
        override suspend fun getText(url: String) = body
        override suspend fun <T> getStream(url: String, block: (InputStream) -> T): T = block(body.byteInputStream())
    }

    private fun list(epgCount: Int): String {
        val urls = (1..epgCount).joinToString(",") { "https://e/$it.xml.gz" }
        return "#EXTM3U x-tvg-url=\"$urls\"\n#EXTINF:-1,A\nhttp://a\n"
    }

    @Test fun usesListEpgWhenFew() = runTest {
        val s = M3uSource(http(list(2)), SourceConfig.M3u("http://l")).load()
        assertEquals(1, s.items.size)
        assertEquals(2, s.epgUrls.size)
    }

    @Test fun skipsWhenListPointsToTooManyEpgs() = runTest {
        val s = M3uSource(http(list(100)), SourceConfig.M3u("http://l")).load()
        assertEquals(0, s.epgUrls.size)
        assertEquals(100, s.skippedEpgUrls)
    }

    private suspend fun failure(body: String) =
        runCatching { M3uSource(http(body), SourceConfig.M3u("http://l/get.php?username=a&password=b")).load() }.exceptionOrNull()

    @Test fun distinguishesFormatAndEmpty() = runTest {
        assertTrue(failure("<!DOCTYPE html><html>Login</html>") is PlaylistFormatException)
        assertTrue(failure("{\"user_info\":{\"auth\":0}}") is PlaylistFormatException)
        assertTrue(failure("Conta expirada") is PlaylistFormatException)
        assertTrue(failure("") is EmptyPlaylistException)
        assertTrue(failure("\uFEFF#EXTM3U\n") is EmptyPlaylistException)
        assertEquals(null, failure("\uFEFF#EXTM3U\n#EXTINF:-1,A\nhttp://a/1.ts\n")) // BOM na frente é aceito
    }

    @Test fun userEpgWins() = runTest {
        val s = M3uSource(http(list(2)), SourceConfig.M3u("http://l", listOf("https/minha.xml"))).load()
        assertEquals(listOf("https/minha.xml"), s.epgUrls)
    }
}
