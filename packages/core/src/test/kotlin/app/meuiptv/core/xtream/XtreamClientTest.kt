package app.meuiptv.core.xtream

import app.meuiptv.core.model.Kind
import app.meuiptv.core.net.HttpClient
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream

class XtreamClientTest {
    private class FakeHttp(val routes: Map<String?, String>) : HttpClient {
        override suspend fun getText(url: String): String {
            val action = Regex("action=([a-z_]+)").find(url)?.groupValues?.get(1)
            return routes[action] ?: "[]"
        }
        override suspend fun <T> getStream(url: String, block: (InputStream) -> T): T = block(getText(url).byteInputStream())
    }

    private val creds = XtreamCredentials("exemplo.com:8080/", "user", "p@ss")

    @Test fun normalizesServerAndHidesPassword() {
        assertEquals("http://exemplo.com:8080", creds.base)
        assertFalse(creds.toString().contains("p@ss"))
        assertEquals("http://exemplo.com:8080/live/user/p%40ss/10.m3u8", XtreamUrls(creds).live(10))
    }

    @Test fun loginRejected() = runTest {
        val c = XtreamClient(FakeHttp(mapOf(null to """{"user_info":{"auth":0}}""")), creds)
        assertTrue(runCatching { c.login() }.exceptionOrNull() is XtreamAuthException)
    }

    @Test fun loginReadsStringNumbers() = runTest {
        val c = XtreamClient(FakeHttp(mapOf(null to """{"user_info":{"auth":1,"status":"Active","exp_date":"1800000000","max_connections":"2"}}""")), creds)
        val info = c.login()
        assertTrue(info.active)
        assertEquals(1_800_000_000_000L, info.expiresAtMs)
        assertEquals(2, info.maxConnections)
    }

    @Test fun buildsCatalogTolerantly() = runTest {
        val c = XtreamClient(
            FakeHttp(
                mapOf(
                    "get_live_categories" to """[{"category_id":"1","category_name":"Esportes"}]""",
                    "get_live_streams" to """[{"stream_id":"10","name":"Canal","category_id":"1","tv_archive":1,"stream_icon":null},{"name":"sem id"}]""",
                    "get_vod_streams" to """[{"stream_id":20,"name":"Filme","category_id":"5","container_extension":"mkv"}]""",
                    "get_series" to """{"erro":"objeto no lugar de array"}""",
                )
            ),
            creds,
        )
        val cat = c.catalog()
        assertEquals(2, cat.items.size)
        val live = cat.ofKind(Kind.LIVE).single()
        assertEquals("x:l:10", live.id)
        assertTrue(live.hasArchive)
        assertEquals(null, live.logo)
        assertTrue(live.fallbackUrl!!.endsWith("/10.ts"))
        assertTrue(cat.ofKind(Kind.MOVIE).single().streamUrl!!.endsWith("/20.mkv"))
        assertEquals("Esportes", cat.categories.first { it.kind == Kind.LIVE }.name)
        // A UI agrupa por nome; sem nome conhecido, fica o id.
        assertEquals("Esportes", live.categoryId)
        assertEquals("5", cat.ofKind(Kind.MOVIE).single().categoryId)
    }

    @Test fun richMoviesAndSeries() = runTest {
        val c = XtreamClient(
            FakeHttp(
                mapOf(
                    "get_vod_categories" to """[{"category_id":"5","category_name":"Comédia"}]""",
                    // Mesmo id em outra seção: não pode trocar o nome da categoria dos filmes.
                    "get_series_categories" to """[{"category_id":"5","category_name":"Animação"}]""",
                    "get_vod_streams" to """[{"stream_id":"20","name":"The General (1926)","category_id":"5","stream_icon":"http://img/p.jpg","rating":"8.1"}]""",
                    "get_series" to """[{"series_id":"7","category_id":"5","name":"Caminandes","cover":"http://img/c.jpg","plot":"Uma lhama","backdrop_path":["http://img/b.jpg"],"releaseDate":"2013-01-01","rating":"0"}]""",
                    "get_series_info" to """{"episodes":{"1":[{"id":"72","episode_num":"2","season":"1","title":"Gran Dillama","container_extension":"mp4","info":{"plot":"Cerca"}},{"id":"71","episode_num":1,"season":1,"title":"Llama Drama"}]}}""",
                    "get_vod_info" to """{"info":{"plot":"Um maquinista","backdrop_path":"http://img/f.jpg"}}""",
                )
            ),
            creds,
        )
        val cat = c.catalog()
        val movie = cat.ofKind(Kind.MOVIE).single()
        assertEquals("The General", movie.name)
        assertEquals("Comédia", movie.categoryId)
        assertEquals(1926, movie.year)
        assertEquals("http://img/p.jpg", movie.poster)
        assertEquals("8.1", movie.rating)
        val series = cat.ofKind(Kind.SERIES).single()
        assertEquals("Caminandes", series.seriesTitle)
        assertEquals("Animação", series.categoryId)
        assertEquals(null, series.streamUrl)
        assertEquals(2013, series.year)
        assertEquals(null, series.rating)
        assertEquals("http://img/b.jpg", series.backdrop)

        val eps = c.episodes(series)
        assertEquals(listOf("x:e:71", "x:e:72"), eps.map { it.id })
        assertEquals("Caminandes", eps[0].seriesTitle)
        assertEquals("http://img/c.jpg", eps[0].poster)
        assertTrue(eps[1].streamUrl!!.endsWith("/series/user/p%40ss/72.mp4"))

        val full = c.movieDetails(movie)
        assertEquals("Um maquinista", full.plot)
        assertEquals("http://img/f.jpg", full.backdrop)
    }

    @Test fun detectsXtreamLinks() {
        val x = app.meuiptv.core.source.XtreamLink.parse("http://tv.exemplo.com:8080/get.php?username=ana&password=s%26nha&type=m3u_plus&output=mpegts")!!
        assertEquals("http://tv.exemplo.com:8080", x.server)
        assertEquals("ana", x.user)
        assertEquals("s&nha", x.pass)
        assertEquals(null, app.meuiptv.core.source.XtreamLink.parse("https://iptv-org.github.io/iptv/countries/br.m3u"))
        assertEquals(null, app.meuiptv.core.source.XtreamLink.parse("http://x.com/get.php?username=ana"))
    }

    @Test fun fallsBackToM3uWhenApiFails() = runTest {
        val link = "http://tv.exemplo.com:8080/get.php?username=ana&password=x&type=m3u_plus"
        val cfg = app.meuiptv.core.source.XtreamLink.parse(link)!!
        assertEquals(link, cfg.m3uLink)
        // player_api.php devolve página de erro; get.php devolve a lista.
        val http = object : HttpClient {
            override suspend fun getText(url: String) = if ("player_api.php" in url) "<html>blocked</html>" else error("x")
            override suspend fun <T> getStream(url: String, block: (InputStream) -> T): T {
                assertTrue("get.php" in url)
                return block("#EXTM3U\n#EXTINF:-1 group-title=\"News\",Canal\nhttp://tv.exemplo.com:8080/ana/x/1\n".byteInputStream())
            }
        }
        val snap = app.meuiptv.core.source.XtreamSource(http, cfg).load()
        assertEquals(1, snap.items.size)
        assertTrue(snap.note!!.contains("M3U"))
        // Sem link de plano B, o erro da API aparece.
        val noLink = runCatching { app.meuiptv.core.source.XtreamSource(http, cfg.copy(m3uLink = null)).load() }.exceptionOrNull()
        assertTrue(noLink is XtreamResponseException)
    }

    @Test fun normalizesPastedServer() {
        val n = XtreamCredentials::normalizeServer
        assertEquals("http://tv.exemplo.com:8080", n("tv.exemplo.com:8080"))
        assertEquals("http://tv.exemplo.com:8080", n(" http://tv.exemplo.com:8080/ "))
        assertEquals("http://tv.exemplo.com:8080", n("http://tv.exemplo.com:8080/player_api.php"))
        assertEquals("http://tv.exemplo.com:8080", n("http://tv.exemplo.com:8080/get.php?username=a&password=b&type=m3u_plus"))
        assertEquals("https://x.com/painel", n("https://x.com/painel/xmltv.php?username=a"))
    }

    @Test fun explainsNonXtreamResponses() {
        val c = XtreamClient(FakeHttp(emptyMap()), creds)
        fun msg(body: String) = runCatching { c.parse(body) }.exceptionOrNull()
        assertTrue(msg("") is XtreamResponseException)
        assertTrue(msg("<html><body>403</body></html>")!!.message!!.contains("página"))
        assertTrue(msg("Access denied") is XtreamResponseException)
        assertEquals(null, msg("\uFEFF {\"user_info\":{\"auth\":1}}")) // BOM e espaços na frente são tolerados
    }

    @Test fun decodesBase64Epg() = runTest {
        // "Jornal" e "Notícias" em base64
        val c = XtreamClient(
            FakeHttp(mapOf("get_short_epg" to """{"epg_listings":[{"title":"Sm9ybmFs","description":"Tm90w61jaWFz","start_timestamp":"100","stop_timestamp":"200"}]}""")),
            creds,
        )
        val p = c.shortEpg(10).single()
        assertEquals("Jornal", p.title)
        assertEquals("Notícias", p.description)
        assertEquals(100_000L, p.startMs)
    }
}
