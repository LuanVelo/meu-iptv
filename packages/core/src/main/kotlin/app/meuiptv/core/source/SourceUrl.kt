package app.meuiptv.core.source

import java.net.URI

/**
 * Validação única de links de lista (Setup na TV e página de envio).
 * Aceita qualquer endpoint http/https: `lista.m3u`, `.m3u8`, `get.php?username=…&type=m3u_plus`, link sem extensão.
 * Quem decide se é M3U é o conteúdo baixado, não o nome do arquivo.
 */
object SourceUrl {
    sealed interface Check {
        data class Ok(val url: String) : Check
        data class Invalid(val reason: String) : Check
    }

    fun check(raw: String): Check {
        val s = raw.trim()
        if (s.isEmpty()) return Check.Invalid("Informe o link da lista.")
        if (s.any { it.isWhitespace() }) return Check.Invalid("O link tem espaços no meio. Copie de novo, inteiro.")
        val uri = runCatching { URI(s) }.getOrNull()
            ?: return Check.Invalid("Esse link tem caracteres que não podem estar numa URL.")
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return Check.Invalid("O link precisa começar com http:// ou https://")
        if (uri.host.isNullOrBlank()) return Check.Invalid("Falta o endereço do servidor no link.")
        if (uri.port > 65535) return Check.Invalid("A porta do link é inválida.")
        // Esquema em minúsculas: OkHttp e ExoPlayer não aceitam "HTTP://".
        return Check.Ok(scheme + s.substring(uri.scheme.length))
    }

    private val SECRET_KEYS = setOf("username", "password", "user", "pass", "token", "key", "auth", "u", "p")
    private val STREAM_DIRS = setOf("live", "movie", "series", "timeshift")

    /**
     * Versão do link segura para log: mantém servidor, caminho e nomes dos parâmetros; esconde valores
     * de login/token e os segmentos de usuário/senha dos caminhos Xtream (`/live/U/P/1.ts`).
     */
    fun redact(url: String): String {
        if (url.startsWith("file://")) return "file://…/" + url.substringAfterLast('/')
        val uri = runCatching { URI(url) }.getOrNull() ?: return "<link inválido>"
        val host = uri.host ?: return "<link inválido>"
        val port = if (uri.port > 0) ":${uri.port}" else ""
        val segs = uri.rawPath.orEmpty().split('/').toMutableList()
        val i = segs.indexOfFirst { it.lowercase() in STREAM_DIRS }
        if (i >= 0 && segs.size > i + 3) { segs[i + 1] = "***"; segs[i + 2] = "***" }
        val query = uri.rawQuery?.split('&')?.joinToString("&") { kv ->
            val k = kv.substringBefore('=')
            if ('=' in kv && k.lowercase() in SECRET_KEYS) "$k=***" else kv
        }
        return "${uri.scheme}://$host$port${segs.joinToString("/")}" + (query?.let { "?$it" } ?: "")
    }
}

/** Categorias de falha ao carregar a fonte. As mensagens nunca contêm o link (pode ter usuário e senha). */
sealed class SourceException(message: String) : Exception(message)

/** O servidor respondeu, mas não com uma lista M3U (página HTML, JSON, texto solto). */
class PlaylistFormatException(message: String) : SourceException(message)

/** Lista válida, mas sem nenhum canal, filme ou série. */
class EmptyPlaylistException(message: String = "A lista não tem nenhum canal, filme ou série.") : SourceException(message)
