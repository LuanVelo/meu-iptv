package app.meuiptv.tv

import android.app.Application
import app.meuiptv.tv.data.AppContainer
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade

class MeuIptvApp : Application(), SingletonImageLoader.Factory {
    /** DI manual: um único container de dependências por processo. */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /**
     * Imagens pelo mesmo OkHttp do app: conexões compartilhadas e o nosso User-Agent.
     * Sem isso o Coil usa um cliente próprio ("okhttp/x"), que servidores como a Wikimedia recusam (403).
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.okHttp })) }
            // Sem crossfade: cada imagem que chega animando obrigava a tela inteira a redesenhar por ~200 ms.
            // A arte com o título fica por baixo e a imagem simplesmente aparece por cima.
            .crossfade(false)
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
            .build()
}
