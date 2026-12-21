package app.meuiptv.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.meuiptv.tv.data.ListFilter
import app.meuiptv.tv.player.ExoPlayerEngine
import app.meuiptv.tv.ui.live.LiveViewModel
import app.meuiptv.tv.ui.vod.VodViewModel
import app.meuiptv.tv.ui.setup.SetupScreen
import app.meuiptv.tv.ui.setup.SendFromPhoneScreen
import androidx.compose.runtime.saveable.rememberSaveable
import app.meuiptv.tv.ui.shell.AppShell
import app.meuiptv.tv.ui.shell.LoadingGate
import app.meuiptv.tv.ui.theme.MeuIptvTheme

class MainActivity : ComponentActivity() {
    private val live: LiveViewModel by viewModels()
    private val vod: VodViewModel by viewModels()
    private lateinit var engine: ExoPlayerEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as MeuIptvApp).container
        val repo = container.repository
        engine = ExoPlayerEngine(this, container.okHttp)

        // Abre do cache na hora; sincroniza em 2º plano só se estiver velho.
        if (repo.source() != null) repo.syncIfStale()

        setContent {
            MeuIptvTheme {
                var hasSource by remember { mutableStateOf(repo.source() != null) }
                var sending by remember { mutableStateOf(false) }
                // Carregamento só ao abrir o app (girar a tela ou voltar do fundo não repete).
                var ready by rememberSaveable { mutableStateOf(false) }
                if (!hasSource && sending) {
                    BackHandler { sending = false }
                    SendFromPhoneScreen(
                        currentEpg = emptyList(),
                        onReceived = { repo.saveSource(it); live.setFilter(ListFilter.All) },
                        onClose = { sending = false; hasSource = repo.source() != null },
                    )
                } else if (!hasSource) {
                    // Primeira vez: sem lista não há o que mostrar.
                    SetupScreen(
                        current = null, canCancel = false,
                        onSave = { repo.saveSource(it); live.setFilter(ListFilter.All); hasSource = true },
                        onCancel = {},
                        onSendFromPhone = { sending = true },
                    )
                } else if (!ready) {
                    LoadingGate(vod, onReady = { ready = true })
                } else {
                    AppShell(live, vod, engine, repo, onExit = ::finish)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (::engine.isInitialized && engine.request.value != null) engine.play() // volta tocando de onde estava
    }

    override fun onStop() {
        super.onStop()
        engine.pause() // app em segundo plano não segura o stream
    }

    override fun onDestroy() {
        engine.release()
        super.onDestroy()
    }
}
