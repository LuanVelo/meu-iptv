package app.meuiptv.core.search

import java.text.Normalizer

/** Busca sem acento e sem caixa: "São Paulo" → "sao paulo". */
object TextNormalizer {
    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex("\\s+")

    fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(MARKS, "")
            .lowercase()
            .replace(SPACES, " ")
            .trim()
}
