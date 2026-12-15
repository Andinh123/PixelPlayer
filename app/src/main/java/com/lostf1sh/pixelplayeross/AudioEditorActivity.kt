package com.lostf1sh.pixelplayeross

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.lostf1sh.pixelplayeross.data.preferences.AppThemeMode
import com.lostf1sh.pixelplayeross.data.preferences.InterfaceAppearance
import com.lostf1sh.pixelplayeross.data.preferences.ThemePreferencesRepository
import com.lostf1sh.pixelplayeross.data.preferences.ThemePreset
import com.lostf1sh.pixelplayeross.presentation.components.SongPickerBottomSheet
import com.lostf1sh.pixelplayeross.presentation.screens.AudioEditorScreen
import com.lostf1sh.pixelplayeross.presentation.viewmodel.AudioEditorViewModel
import com.lostf1sh.pixelplayeross.presentation.viewmodel.PlayerViewModel
import com.lostf1sh.pixelplayeross.ui.theme.PixelPlayerTheme
import com.lostf1sh.pixelplayeross.utils.AppLocaleManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** The song editor. An activity of its own, so it opens from any song's menu without a nav graph. */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class AudioEditorActivity : ComponentActivity() {

    private val viewModel: AudioEditorViewModel by viewModels()
    private val playerViewModel: PlayerViewModel by viewModels()

    @Inject
    lateinit var themePreferencesRepository: ThemePreferencesRepository

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleManager.wrapContext(newBase))
    }

    @kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        viewModel.load(intent.getStringExtra(EXTRA_SONG_ID).orEmpty())

        setContent {
            val themeMode by themePreferencesRepository.appThemeModeFlow
                .collectAsStateWithLifecycle(initialValue = AppThemeMode.FOLLOW_SYSTEM)
            val themePreset by themePreferencesRepository.themePresetFlow
                .collectAsStateWithLifecycle(initialValue = ThemePreset.DEFAULT)
            val appearance by themePreferencesRepository.interfaceAppearanceFlow
                .collectAsStateWithLifecycle(initialValue = InterfaceAppearance())
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            var picking by remember { mutableStateOf(false) }

            LaunchedEffect(state.savedUri) {
                if (state.savedUri == null) return@LaunchedEffect
                Toast.makeText(this@AudioEditorActivity, R.string.audio_editor_saved, Toast.LENGTH_SHORT).show()
                finish()
            }

            PixelPlayerTheme(
                darkTheme = when (themeMode) {
                    AppThemeMode.DARK -> true
                    AppThemeMode.LIGHT -> false
                    else -> isSystemInDarkTheme()
                },
                themePreset = themePreset,
                interfaceAppearance = appearance
            ) {
                AudioEditorScreen(
                    state = state,
                    viewModel = viewModel,
                    onAddSongs = { picking = true },
                    onBack = ::finish
                )
                if (picking) {
                    SongPickerBottomSheet(
                        initiallySelectedSongIds = emptySet(),
                        onDismiss = { picking = false },
                        onConfirm = {
                            picking = false
                            viewModel.addMergeSongs(it)
                        },
                        playerViewModel = playerViewModel
                    )
                }
            }
        }
    }

    companion object {
        private const val EXTRA_SONG_ID = "song_id"

        fun intent(context: Context, songId: String): Intent =
            Intent(context, AudioEditorActivity::class.java).putExtra(EXTRA_SONG_ID, songId)
    }
}
