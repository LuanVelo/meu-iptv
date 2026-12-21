package app.meuiptv.core.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceUrlTest {
    private fun ok(s: String) = (SourceUrl.check(s) as SourceUrl.Check.Ok).url
    private fun invalid(s: String) = SourceUrl.check(s) is SourceUrl.Check.Invalid

    @Test fun acceptsAnyHttpEndpoint() {
        assertEquals("http://tv.exemplo.com:8080/get.php?username=a&password=b&type=m3u_plus&output=ts",
            ok("http://tv.exemplo.com:8080/get.php?username=a&password=b&type=m3u_plus&output=ts"))
        assertEquals("https://exemplo.com/playlist", ok("  https://exemplo.com/playlist  ")) // sem extensão
        assertEquals("https://exemplo.com/a.m3u8?token=x", ok("https://exemplo.com/a.m3u8?token=x"))
        assertEquals("http://exemplo.com/lista.m3u", ok("HTTP://exemplo.com/lista.m3u")) // esquema normalizado
        assertEquals("http://192.168.0.10:8766/l.m3u", ok("http://192.168.0.10:8766/l.m3u"))
    }

    @Test fun rejectsWhatCannotWork() {
        assertTrue(invalid(""))
        assertTrue(invalid("exemplo.com/lista.m3u"))
        assertTrue(invalid("ftp://exemplo.com/lista.m3u"))
        assertTrue(invalid("http://"))
        assertTrue(invalid("http://exemplo.com/lista com espaço.m3u"))
    }

    @Test fun redactsCredentials() {
        val r = SourceUrl.redact("http://tv.exemplo.com:8080/get.php?username=ana&password=s3nha&type=m3u_plus")
        assertEquals("http://tv.exemplo.com:8080/get.php?username=***&password=***&type=m3u_plus", r)
        val s = SourceUrl.redact("http://tv.exemplo.com:8080/live/ana/s3nha/123.ts")
        assertEquals("http://tv.exemplo.com:8080/live/***/***/123.ts", s)
        val t = SourceUrl.redact("https://cdn.exemplo.com/a.m3u8?token=abc&q=1")
        assertFalse("abc" in t)
        assertEquals("file://…/enviada.m3u", SourceUrl.redact("file:///data/user/0/x/files/listas/enviada.m3u"))
    }
}
