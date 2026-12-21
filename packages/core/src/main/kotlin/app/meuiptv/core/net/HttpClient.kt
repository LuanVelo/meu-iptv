package app.meuiptv.core.net

import java.io.InputStream

/** O core não conhece OkHttp: cada plataforma entrega a sua implementação. */
interface HttpClient {
    suspend fun getText(url: String): String

    /** Para listas e EPG grandes: lê em streaming. O stream é fechado por quem chama `block`. */
    suspend fun <T> getStream(url: String, block: (InputStream) -> T): T
}

class HttpException(val code: Int, message: String) : Exception(message)
