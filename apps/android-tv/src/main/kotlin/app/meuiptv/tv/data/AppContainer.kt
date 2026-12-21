package app.meuiptv.tv.data

import android.content.Context
import app.meuiptv.core.net.HttpClient
import app.meuiptv.tv.BuildConfig
import app.meuiptv.tv.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    val userAgent = "MeuIPTV/${BuildConfig.VERSION_NAME} (Android TV)"

    /** Escopo do processo: sincronização continua mesmo trocando de tela. */
    val appScope = CoroutineScope(SupervisorJob())

    /** Um OkHttpClient para tudo (API, listas, imagens, vídeo): compartilha conexões e cache. */
    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true) // provedores redirecionam https → http e vice-versa
        .addInterceptor { chain ->
            val req = chain.request()
            // Respeita o User-Agent exigido pelo canal (M3U http-user-agent); senão usa o nosso.
            if (req.header("User-Agent") != null) chain.proceed(req)
            else chain.proceed(req.newBuilder().header("User-Agent", userAgent).build())
        }
        .build()

    val http: HttpClient = OkHttpTransport(okHttp)

    private val prefs = context.getSharedPreferences("meuiptv_prefs", Context.MODE_PRIVATE)
    val db: AppDatabase = AppDatabase.create(context)
    val repository = CatalogRepository(db, http, SourceSettings(prefs), appScope)
}
