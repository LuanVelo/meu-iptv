package app.meuiptv.core.xmltv

import org.junit.Assert.assertEquals
import org.junit.Test

class XmltvParserTest {
    @Test fun parsesTimeWithOffset() {
        // 12:00 em -0300 = 15:00 UTC
        assertEquals(XmltvParser.parseTime("20261220150000 +0000"), XmltvParser.parseTime("20261220120000 -0300"))
        assertEquals(1_797_778_800_000L, XmltvParser.parseTime("20261220150000 +0000"))
        assertEquals(0L, XmltvParser.parseTime("lixo"))
    }

    @Test fun keepsOnlyWindowAndSorts() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="a"><display-name>A</display-name></channel>
              <programme start="20261220140000 +0000" stop="20261220150000 +0000" channel="a"><title>Depois</title></programme>
              <programme start="20261220130000 +0000" stop="20261220140000 +0000" channel="a"><title>Agora</title><desc>Descrição</desc></programme>
              <programme start="20261219000000 +0000" stop="20261219010000 +0000" channel="a"><title>Antigo</title></programme>
              <programme start="20261220130000 +0000" stop="20261220140000 +0000" channel="b"><title>Outro</title></programme>
            </tv>
        """.trimIndent()
        val from = XmltvParser.parseTime("20261220123000 +0000")
        val to = XmltvParser.parseTime("20261221000000 +0000")
        val data = XmltvParser.parse(xml.byteInputStream(), from, to)
        val epg = data.programmes
        assertEquals(listOf("Agora", "Depois"), epg["a"]!!.map { it.title })
        assertEquals("Descrição", epg["a"]!![0].description)
        assertEquals(1, epg["b"]!!.size)
        assertEquals(listOf("A"), data.channelNames["a"])
    }

    @Test fun readsGzipTransparently() {
        val xml = """<tv><channel id="x"><display-name>X</display-name></channel>
            <programme start="20261220130000 +0000" stop="20261220140000 +0000" channel="x"><title>T</title></programme></tv>"""
        val gz = java.io.ByteArrayOutputStream().also { o -> java.util.zip.GZIPOutputStream(o).use { it.write(xml.toByteArray()) } }.toByteArray()
        val data = XmltvParser.parse(gz.inputStream(), 0, Long.MAX_VALUE)
        assertEquals("T", data.programmes["x"]!!.single().title)
    }
}
