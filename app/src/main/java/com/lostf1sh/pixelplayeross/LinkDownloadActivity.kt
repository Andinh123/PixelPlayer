package com.lostf1sh.pixelplayeross

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lostf1sh.pixelplayeross.data.download.SharedLink
import com.lostf1sh.pixelplayeross.data.preferences.AppThemeMode
import com.lostf1sh.pixelplayeross.data.preferences.InterfaceAppearance
import com.lostf1sh.pixelplayeross.data.preferences.ThemePreferencesRepository
import com.lostf1sh.pixelplayeross.data.preferences.ThemePreset
import com.lostf1sh.pixelplayeross.presentation.components.LinkDownloadSheet
import com.lostf1sh.pixelplayeross.presentation.viewmodel.LinkDownloadsViewModel
import com.lostf1sh.pixelplayeross.ui.theme.PixelPlayerTheme
import com.lostf1sh.pixelplayeross.utils.AppLocaleManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Receives links, and text files full of them, shared from YouTube and other apps. Shown as a sheet on top of the app they came from. */
@AndroidEntryPoint
class LinkDownloadActivity : ComponentActivity() {

    private val viewModel: LinkDownloadsViewModel by viewModels()

    @Inject
    lateinit var themePreferencesRepository: ThemePreferencesRepository

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openShared(intent)

        setContent {
            val themeMode by themePreferencesRepository.appThemeModeFlow
                .collectAsStateWithLifecycle(initialValue = AppThemeMode.FOLLOW_SYSTEM)
            val themePreset by themePreferencesRepository.themePresetFlow
                .collectAsStateWithLifecycle(initialValue = ThemePreset.DEFAULT)
            val appearance by themePreferencesRepository.interfaceAppearanceFlow
                .collectAsStateWithLifecycle(initialValue = InterfaceAppearance())
            val prompt by viewModel.prompt.collectAsStateWithLifecycle()
            val audioPreset by viewModel.preset.collectAsStateWithLifecycle()

            PixelPlayerTheme(
                darkTheme = when (themeMode) {
                    AppThemeMode.DARK -> true
                    AppThemeMode.LIGHT -> false
                    else -> isSystemInDarkTheme()
                },
                themePreset = themePreset,
                interfaceAppearance = appearance
            ) {
                prompt?.let { current ->
                    LinkDownloadSheet(
                        prompt = current,
                        preset = audioPreset,
                        onPresetChange = viewModel::setPreset,
                        onDownload = { link ->
                            viewModel.download(link) {
                                Toast.makeText(this, R.string.link_download_started, Toast.LENGTH_SHORT).show()
                                finish()
                            }
                        },
                        onDownloadAll = { links ->
                            viewModel.downloadAll(links) {
                                val message = resources.getQuantityString(
                                    R.plurals.link_batch_started, links.size, links.size
                                )
                                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                                finish()
                            }
                        },
                        onPlay = ::play,
                        onDismiss = ::finish
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openShared(intent)
    }

    private fun openShared(intent: Intent) {
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val file = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
        // Some apps send a picture or the like along with the link.
        if (file != null && SharedLink.parse(text) == null) viewModel.openFile(file) else viewModel.openPrompt(text)
    }

    private fun play(uri: Uri) {
        startActivity(
            Intent(Intent.ACTION_VIEW, uri, this, ExternalPlayerActivity::class.java)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
        finish()
    }

    companion object {
        /** Asks what to download from [file], a text file with a link on each line. */
        fun openFileIntent(context: Context, file: Uri): Intent =
            Intent(context, LinkDownloadActivity::class.java)
                .setAction(Intent.ACTION_SEND)
                .putExtra(Intent.EXTRA_STREAM, file)
    }
}
