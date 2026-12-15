package com.moriafly.universeplayer

import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Bundle
import android.os.LocaleList
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moriafly.universeplayer.data.settings.AppLocales
import com.moriafly.universeplayer.ui.main.LocalPlayerDocuments
import com.moriafly.universeplayer.ui.main.PlayerDocuments
import com.moriafly.universeplayer.ui.main.PlayerViewModel
import com.moriafly.universeplayer.ui.main.UniversePlayerApp
import com.moriafly.universeplayer.ui.main.externalAudioUris
import com.moriafly.universeplayer.ui.screen.equalizer.EqualizerViewModel
import com.moriafly.universeplayer.ui.screen.lyricseditor.LyricsViewModel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val playerViewModel by viewModels<PlayerViewModel>()
    private val equalizerViewModel by viewModels<EqualizerViewModel> {
        viewModelFactory {
            initializer { EqualizerViewModel(application, playerViewModel.service) }
        }
    }
    private val lyricsViewModel by viewModels<LyricsViewModel> {
        viewModelFactory {
            initializer { LyricsViewModel(application, playerViewModel.service) }
        }
    }
    private lateinit var documents: PlayerDocuments

    private var requestedLocales by mutableStateOf(LocaleList.getEmptyLocaleList())
    internal val selectedLanguage: Locale? get() = requestedLocales[0]

    internal fun setAppLanguage(language: Locale?) {
        if (selectedLanguage != language) requestedLocales = AppLocales.select(this, language)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        requestedLocales = AppLocales.requested(this)
    }

    override fun onResume() {
        super.onResume()
        // An explicit language and "follow system" can have identical resource configurations.
        requestedLocales = AppLocales.requested(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge()

        documents = PlayerDocuments(
            activity = this,
            playerViewModel = playerViewModel,
            equalizerViewModel = equalizerViewModel,
            lyricsViewModel = lyricsViewModel,
        )
        documents.restore(savedInstanceState)
        documents.observeRequests()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                playerViewModel.syncPlaylists(automatic = true)
                playerViewModel.service.filterNotNull().first().resumeSavedPlayback()
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                playerViewModel.libraryRestarts.collect {
                    startActivity(
                        Intent(this@MainActivity, LibraryRestartActivity::class.java)
                            .putExtra(LibraryRestartActivity.PreviousPid, android.os.Process.myPid()),
                    )
                }
            }
        }
        setContent {
            val context = remember(requestedLocales, LocalConfiguration.current) {
                AppLocales.localized(this, requestedLocales)
            }
            val configuration = Configuration(context.resources.configuration)
            val rtl = configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
            CompositionLocalProvider(
                LocalContext provides context,
                LocalConfiguration provides configuration,
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                LocalPlayerDocuments provides documents,
            ) {
                UniversePlayerApp(
                    viewModel = playerViewModel,
                    equalizerViewModel = equalizerViewModel,
                    lyricsViewModel = lyricsViewModel,
                )
            }
        }
        // A recreated activity still carries the original intent; only a
        // fresh start should play the file another app handed over.
        if (savedInstanceState == null) openExternalAudio(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openExternalAudio(intent)
    }

    private fun openExternalAudio(intent: Intent?) {
        val uris = externalAudioUris(intent)
        if (uris.isNotEmpty()) playerViewModel.openExternalAudio(uris)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        documents.save(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onStop() {
        playerViewModel.service.value?.checkpointPlayback()
        lyricsViewModel.checkpointLyricsEditor()
        super.onStop()
    }
}
