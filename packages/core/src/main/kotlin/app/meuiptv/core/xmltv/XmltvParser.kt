package app.meuiptv.core.xmltv

import app.meuiptv.core.model.Programme
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.GZIPInputStream

data class XmltvData(
    /** id do canal no XMLTV → programas ordenados. */
    val programmes: Map<String, List<Programme>>,
    /** id do canal no XMLTV → nomes (display-name). Usado para casar por nome. */
    val channelNames: Map<String, List<String>>,
)

/**
 * XMLTV em streaming (pull parser). Guarda só a janela [fromMs, toMs]
 * para não lotar a memória com dias de programação. Aceita `.gz` (detecta pelo conteúdo).
 */
object XmltvParser {

    fun parse(input: InputStream, fromMs: Long, toMs: Long): XmltvData {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(maybeGunzip(input), null)
        val out = HashMap<String, MutableList<Programme>>()
        val names = HashMap<String, MutableList<String>>()

        var channel: String? = null
        var channelDef: String? = null
        var start = 0L
        var stop = 0L
        var title = ""
        var desc = ""
        var inWindow = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "channel" -> channelDef = parser.getAttributeValue(null, "id")
                    "display-name" -> channelDef?.let { id ->
                        parser.nextText().trim().takeIf { it.isNotEmpty() }?.let { names.getOrPut(id) { ArrayList(2) }.add(it) }
                    }
                    "programme" -> {
                        channel = parser.getAttributeValue(null, "channel")
                        start = parseTime(parser.getAttributeValue(null, "start"))
                        stop = parseTime(parser.getAttributeValue(null, "stop"))
                        inWindow = channel != null && stop >= fromMs && start <= toMs
                        title = ""; desc = ""
                    }
                    "title" -> if (inWindow && title.isEmpty()) title = parser.nextText().trim()
                    "desc" -> if (inWindow && desc.isEmpty()) desc = parser.nextText().trim()
                }
            } else if (event == XmlPullParser.END_TAG) {
                when (parser.name) {
                    "channel" -> channelDef = null
                    "programme" -> {
                        if (inWindow) out.getOrPut(channel!!) { ArrayList() }.add(Programme(channel, start, stop, title, desc))
                        inWindow = false
                    }
                }
            }
            event = parser.next()
        }
        out.values.forEach { it.sortBy(Programme::startMs) }
        return XmltvData(out, names)
    }

    /** Descompacta se os 2 primeiros bytes forem o "número mágico" do gzip (1f 8b). */
    fun maybeGunzip(input: InputStream): InputStream {
        val b = if (input.markSupported()) input else BufferedInputStream(input)
        b.mark(2)
        val m1 = b.read()
        val m2 = b.read()
        b.reset()
        return if (m1 == 0x1f && m2 == 0x8b) GZIPInputStream(b, 64 * 1024) else b
    }

    private val TIME = Regex("""(\d{4})(\d\d)(\d\d)(\d\d)(\d\d)(\d\d)?\s*([+-]\d{4})?""")

    /** `YYYYMMDDhhmmss +ZZZZ` → epoch ms (UTC). Sem fuso = UTC. Inválido = 0. */
    fun parseTime(s: String?): Long {
        val m = s?.let { TIME.find(it) } ?: return 0
        val g = m.groupValues
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(g[1].toInt(), g[2].toInt() - 1, g[3].toInt(), g[4].toInt(), g[5].toInt(), g[6].ifEmpty { "0" }.toInt())
        }
        var t = cal.timeInMillis
        val tz = g[7]
        if (tz.isNotEmpty()) {
            val sign = if (tz[0] == '-') -1 else 1
            val minutes = tz.substring(1, 3).toInt() * 60 + tz.substring(3, 5).toInt()
            t -= sign * minutes * 60_000L
        }
        return t
    }
}
