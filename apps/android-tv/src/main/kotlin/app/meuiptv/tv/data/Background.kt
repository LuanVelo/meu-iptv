package app.meuiptv.tv.data

import android.os.Process
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Trabalho pesado que não pode disputar com a tela (baixar e salvar a lista, processar o guia).
 * Threads com prioridade de segundo plano: o Android sempre dá a vez para a interface e o vídeo.
 * Duas threads bastam (rede + parse), e numa TV de 4 núcleos sobra folga para a navegação.
 */
private val counter = AtomicInteger()

val BackgroundWork: CoroutineDispatcher = Executors.newFixedThreadPool(2) { r ->
    Thread({
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        r.run()
    }, "meuiptv-bg-${counter.incrementAndGet()}").apply { isDaemon = true }
}.asCoroutineDispatcher()
