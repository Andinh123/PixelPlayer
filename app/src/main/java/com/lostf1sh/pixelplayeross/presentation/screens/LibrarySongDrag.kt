package com.lostf1sh.pixelplayeross.presentation.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.HapticFeedbackConstantsCompat
import com.lostf1sh.pixelplayeross.R
import com.lostf1sh.pixelplayeross.data.model.Song
import com.lostf1sh.pixelplayeross.presentation.utils.LocalAppHapticsConfig
import com.lostf1sh.pixelplayeross.presentation.utils.performAppCompatHapticFeedback
import sh.calvin.reorderable.ReorderableCollectionItemScope

/**
 * A song on its way from position [from] to position [to]. The library is loaded in pages straight
 * from the database, so until the move is saved and loaded again, this is laid over the old order.
 */
internal data class LibrarySongDrag(val song: Song, val from: Int, val to: Int) {

    /** Which item of the loaded list is shown at [position]. */
    fun sourceIndex(position: Int): Int = when (position) {
        to -> from
        in from until to -> position + 1
        in (to + 1)..from -> position - 1
        else -> position
    }

    /**
     * Whether the loaded list still has the order this started from. It no longer does once the move
     * has been loaded, or when songs were added or removed meanwhile.
     */
    fun appliesTo(songIdAt: (Int) -> String?): Boolean {
        val idAtStart = songIdAt(from)
        return (idAtStart == null || idAtStart == song.id) && (from == to || songIdAt(to) != song.id)
    }
}

/** Moves a song when dragged, and offers to send it to the top or the bottom when tapped. */
@Composable
internal fun ReorderableCollectionItemScope.LibrarySongDragHandle(
    enabled: Boolean,
    onDropped: () -> Unit,
    onSendToEdge: (toTop: Boolean) -> Unit
) {
    var isMenuOpen by remember { mutableStateOf(false) }
    val view = LocalView.current
    val haptics = LocalAppHapticsConfig.current
    Box {
        IconButton(
            onClick = { if (enabled) isMenuOpen = true },
            modifier = Modifier
                .draggableHandle(
                    enabled = enabled,
                    onDragStarted = {
                        performAppCompatHapticFeedback(view, haptics, HapticFeedbackConstantsCompat.GESTURE_START)
                    },
                    onDragStopped = {
                        performAppCompatHapticFeedback(view, haptics, HapticFeedbackConstantsCompat.GESTURE_END)
                        onDropped()
                    }
                )
                .size(40.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.DragIndicator,
                contentDescription = stringResource(R.string.cd_drag_handle),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
            for (toTop in listOf(true, false)) {
                DropdownMenuItem(
                    text = {
                        Text(stringResource(if (toTop) R.string.library_reorder_to_top else R.string.library_reorder_to_bottom))
                    },
                    leadingIcon = {
                        Icon(
                            if (toTop) Icons.Rounded.VerticalAlignTop else Icons.Rounded.VerticalAlignBottom,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        isMenuOpen = false
                        onSendToEdge(toTop)
                    }
                )
            }
        }
    }
}
