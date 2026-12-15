package com.lostf1sh.pixelplayeross.presentation.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.lostf1sh.pixelplayeross.R

/** What can be done about a download that failed, such as having a look at the page it came from. */
@Composable
internal fun FailedDownloadMenu(
    url: String,
    errorMessage: String?,
    onRetry: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    var isOpen by remember { mutableStateOf(false) }

    @Composable
    fun Item(icon: ImageVector, textRes: Int, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(stringResource(textRes)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = {
            isOpen = false
            onClick()
        }
    )

    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.link_download_more))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            Item(Icons.Rounded.Refresh, R.string.link_download_retry, onRetry)
            Item(Icons.AutoMirrored.Rounded.OpenInNew, R.string.link_download_open_link) { context.openLink(url) }
            Item(Icons.Rounded.ContentCopy, R.string.link_download_copy_link) { context.copyText(url) }
            Item(Icons.Rounded.Share, R.string.link_download_share_link) { context.shareText(url) }
            if (errorMessage != null) {
                Item(Icons.Rounded.ErrorOutline, R.string.link_download_copy_error) { context.copyText(errorMessage) }
            }
            HorizontalDivider()
            Item(Icons.Rounded.Delete, R.string.link_download_forget, onRemove)
        }
    }
}

private fun Context.openLink(url: String) = try {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
} catch (_: ActivityNotFoundException) {
    Toast.makeText(this, R.string.link_download_no_browser, Toast.LENGTH_SHORT).show()
}

private fun Context.shareText(text: String) = startActivity(
    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
)

private fun Context.copyText(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text))
    // Newer versions of Android show what was copied by themselves.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(this, R.string.link_download_copied, Toast.LENGTH_SHORT).show()
    }
}
