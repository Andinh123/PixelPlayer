package com.lostf1sh.pixelplayeross.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import com.lostf1sh.pixelplayeross.data.model.LibraryTabId
import com.lostf1sh.pixelplayeross.data.model.Song
import com.lostf1sh.pixelplayeross.data.model.StorageFilter
import com.lostf1sh.pixelplayeross.data.model.SortOption
import com.lostf1sh.pixelplayeross.presentation.components.MiniPlayerHeight
import com.lostf1sh.pixelplayeross.presentation.selection.dragToSelect
import com.lostf1sh.pixelplayeross.presentation.selection.rememberDragToSelectState
import com.lostf1sh.pixelplayeross.presentation.viewmodel.PlayerViewModel
import com.lostf1sh.pixelplayeross.presentation.components.subcomps.EnhancedSongListItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.paging.compose.LazyPagingItems
import androidx.paging.LoadState
import com.lostf1sh.pixelplayeross.R
import com.lostf1sh.pixelplayeross.presentation.components.ExpressiveScrollBar
import com.lostf1sh.pixelplayeross.presentation.components.animatedScrollbarInset
import com.lostf1sh.pixelplayeross.ui.theme.LocalShowScrollbar
import com.lostf1sh.pixelplayeross.presentation.components.songFastScrollLabel
import androidx.compose.ui.text.style.TextOverflow
import com.lostf1sh.pixelplayeross.presentation.utils.SegmentedItemShapeDefaults
import com.lostf1sh.pixelplayeross.presentation.utils.getSegmentedItemShape
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState


@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibrarySongsTab(
    songs: LazyPagingItems<Song>,
    isLoading: Boolean,
    playerViewModel: PlayerViewModel,
    bottomBarHeight: Dp,
    onMoreOptionsClick: (Song) -> Unit,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    sortOption: SortOption,
    secondarySortOption: SortOption? = null,
    isSelectionMode: Boolean = false,
    selectedSongIds: Set<String> = emptySet(),
    onSongLongPress: (Song) -> Unit = {},
    onSongSelectionToggle: (Song) -> Unit = {},
    getSelectionIndex: (String) -> Int? = { null },
    currentSelectedSongIds: () -> Set<String> = { emptySet() },
    onSongDragSelectionChange: (select: List<Song>, deselect: List<Song>) -> Unit = { _, _ -> },
    onLocateCurrentSongVisibilityChanged: (Boolean) -> Unit = {},
    onRegisterLocateCurrentSongAction: ((() -> Unit)?) -> Unit = {},
    storageFilter: StorageFilter = StorageFilter.ALL,
    hasCurrentSong: Boolean = false,
    isReordering: Boolean = false,
    onMoveSong: (songId: String, afterId: String?, beforeId: String?) -> Job = { _, _, _ -> Job() },
    onMoveSongToEdge: (songId: String, toTop: Boolean) -> Job = { _, _ -> Job() }
) {
    val listState = rememberRestoredLazyListState(songs)
    val dummyListState = rememberLazyListState()
    val pullToRefreshState = rememberPullToRefreshState()
    val coroutineScope = rememberCoroutineScope()
    val visibilityCallback by rememberUpdatedState(onLocateCurrentSongVisibilityChanged)
    val registerActionCallback by rememberUpdatedState(onRegisterLocateCurrentSongAction)
    val dragSelectState = rememberDragToSelectState<Song>()

    val isCustomOrder = sortOption == SortOption.SongCustomOrder
    val showDragHandles = isReordering && isCustomOrder
    var lastSongDrag by remember(songs) { mutableStateOf<LibrarySongDrag?>(null) }
    val loadedSongAt: (Int) -> Song? = remember(songs) {
        { index -> if (index in 0 until songs.itemCount) songs.peek(index) else null }
    }
    val activeSongDrag: () -> LibrarySongDrag? = {
        lastSongDrag?.takeIf { isCustomOrder && it.appliesTo { index -> loadedSongAt(index)?.id } }
    }
    val shownSongAt: (Int) -> Song? = { position ->
        val drag = activeSongDrag()
        when {
            drag == null -> loadedSongAt(position)
            position == drag.to -> drag.song
            else -> loadedSongAt(drag.sourceIndex(position))
        }
    }
    // Once the list has moved on, or reordering is left, an old move must not be drawn again: the
    // order it started from comes back when the moves are cancelled.
    LaunchedEffect(songs.itemSnapshotList, showDragHandles) {
        if (!showDragHandles || activeSongDrag() == null) lastSongDrag = null
    }
    val reorderableState = rememberReorderableLazyListState(
        lazyListState = listState,
        scrollThresholdPadding = PaddingValues(
            bottom = if (hasCurrentSong) bottomBarHeight + MiniPlayerHeight else bottomBarHeight
        ),
        onMove = { from, to ->
            val drag = activeSongDrag()
            val song = drag?.song ?: loadedSongAt(from.index)
            if (song != null && to.index in 0 until songs.itemCount) {
                lastSongDrag = LibrarySongDrag(song = song, from = drag?.from ?: from.index, to = to.index)
            }
        }
    )
    // Draws the move until the saved order, which normally arrives well before the delay, takes over.
    val saveSongMove: (LibrarySongDrag, () -> Job) -> Unit = { move, save ->
        coroutineScope.launch {
            save().join()
            delay(SONG_DROP_SETTLE_MS)
            if (lastSongDrag === move) lastSongDrag = null
        }
    }
    val onSongSentToEdge: (Song, Int, Boolean) -> Unit = { song, position, toTop ->
        val move = LibrarySongDrag(
            song = song,
            from = activeSongDrag()?.from ?: position,
            to = if (toTop) 0 else songs.itemCount - 1
        )
        // The list would otherwise follow the song when it was the first one on the screen.
        listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        lastSongDrag = move
        saveSongMove(move) { onMoveSongToEdge(song.id, toTop) }
    }
    val onSongDropped: () -> Unit = {
        val drag = activeSongDrag()
        if (drag == null || drag.from == drag.to) {
            lastSongDrag = null
        } else {
            val above = shownSongAt(drag.to - 1)?.id
            val below = shownSongAt(drag.to + 1)?.id
            saveSongMove(drag) { onMoveSong(drag.song.id, above, below) }
        }
    }
    val songFastScrollLabelProvider = remember(songs, sortOption) {
        { index: Int ->
            songFastScrollLabel(
                song = songs.peek(index),
                sortOption = sortOption
            )
        }
    }
    val currentSongId by remember(playerViewModel) {
        playerViewModel.stablePlayerState
            .map { it.currentSong?.id }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)

    
    val currentSongListIndex = remember(songs.itemSnapshotList, currentSongId) {
        if (currentSongId == null) -1
        else {
            val snapshot = songs.itemSnapshotList
            val indexInSnapshot = snapshot.items.indexOfFirst { it.id == currentSongId }
            if (indexInSnapshot != -1) {
                indexInSnapshot + snapshot.placeholdersBefore
            } else {
                -1
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(playerViewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            playerViewModel.scrollToIndexEvent.collect { request ->
                // A neighbouring pager page (e.g. Liked) is composed too; ignore its requests.
                if (request.tab != LibraryTabId.SONGS) return@collect
                val index = request.index
                if (index >= 0) {
                    val firstVisible = listState.firstVisibleItemIndex
                    if (Math.abs(index - firstVisible) > 20) {
                        listState.scrollToItem(index)
                    } else {
                        listState.animateScrollToItem(index)
                    }
                }
            }
        }
    }

    val locateCurrentSongAction: (() -> Unit)? = remember(currentSongId) {
        if (currentSongId == null) {
            null
        } else {
            {
                playerViewModel.requestLocateCurrentSong(LibraryTabId.SONGS)
            }
        }
    }

    LaunchedEffect(locateCurrentSongAction) {
        registerActionCallback(locateCurrentSongAction)
    }

    ResetScrollOnSortChange(
        sortKey = "${sortOption.storageKey}|${secondarySortOption?.storageKey.orEmpty()}",
        items = songs,
        scrollToTop = { listState.scrollToItem(0) }
    )
    
    LaunchedEffect(currentSongListIndex, songs.itemCount, isLoading, listState, currentSongId) {
        if (songs.itemCount == 0 || isLoading) {
            visibilityCallback(false)
            return@LaunchedEffect
        }
        
        if (currentSongListIndex == -1) {
             visibilityCallback(currentSongId != null)
             return@LaunchedEffect
        }

        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == currentSongListIndex }
            if (itemInfo != null) {
                isItemFullyVisibleInViewport(
                    itemOffset = itemInfo.offset,
                    itemSize = itemInfo.size,
                    viewportStartOffset = layoutInfo.viewportStartOffset,
                    viewportEndOffset = layoutInfo.viewportEndOffset,
                    beforeContentPadding = layoutInfo.beforeContentPadding,
                    afterContentPadding = layoutInfo.afterContentPadding
                )
            } else {
                false
            }
        }
            .distinctUntilChanged()
            .collect { isVisible ->
                visibilityCallback(!isVisible)
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            visibilityCallback(false)
            registerActionCallback(null)
        }
    }

    val refreshState = songs.loadState.refresh
    val reachedEndOfPagination = songs.loadState.append.endOfPaginationReached
    val shouldShowInitialLoading = songs.itemCount == 0 && isLoading

    when {
        refreshState is LoadState.Error && songs.itemCount == 0 -> {
            val error = refreshState.error
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.library_error_loading_songs), style = MaterialTheme.typography.titleMedium)
                    Text(
                        error.localizedMessage ?: stringResource(R.string.error_unknown),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = { songs.retry() }) {
                        Text(stringResource(R.string.library_retry), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        shouldShowInitialLoading -> {
            LazyColumn(
                modifier = Modifier
                    .padding(start = 12.dp, end = 24.dp, bottom = 6.dp)
                    .clip(SegmentedItemShapeDefaults.LibraryContainerShape)
                    .fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = bottomBarHeight + MiniPlayerHeight + ListExtraBottomGap)
            ) {
                items(12, key = { "skeleton_song_$it" }) { index ->
                    EnhancedSongListItem(
                        song = Song.emptySong(),
                        isPlaying = false,
                        isLoading = true,
                        customShape = getSegmentedItemShape(index, 12),
                        isCurrentSong = false,
                        onMoreOptionsClick = {},
                        onClick = {}
                    )
                }
            }
        }
        songs.itemCount == 0 && refreshState is LoadState.NotLoading && reachedEndOfPagination -> {
            LibraryExpressiveEmptyState(
                tabId = LibraryTabId.SONGS,
                storageFilter = storageFilter,
                bottomBarHeight = bottomBarHeight
            )
        }
        else -> {
            Box(modifier = Modifier.fillMaxSize()) {
                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh,
                    state = pullToRefreshState,
                    modifier = Modifier.fillMaxSize(),
                    indicator = {
                        PullToRefreshDefaults.LoadingIndicator(
                            state = pullToRefreshState,
                            isRefreshing = isRefreshing,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        val activeListState = if (songs.itemCount > 0) listState else dummyListState
                        LazyColumn(
                            modifier = Modifier
                                .padding(start = 12.dp, end = animatedScrollbarInset(LocalShowScrollbar.current && (activeListState.canScrollForward || activeListState.canScrollBackward), 22.dp, 12.dp), bottom = 6.dp)
                                .clip(SegmentedItemShapeDefaults.LibraryContainerShape)
                                .dragToSelect(
                                    state = dragSelectState,
                                    listState = activeListState,
                                    itemAt = { index -> shownSongAt(index) },
                                    itemKey = Song::id,
                                    selectedKeys = currentSelectedSongIds,
                                    onSelectionChange = onSongDragSelectionChange,
                                    bottomInset = if (hasCurrentSong) bottomBarHeight + MiniPlayerHeight else bottomBarHeight
                                ),
                            state = activeListState,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = PaddingValues(bottom = bottomBarHeight + MiniPlayerHeight + 30.dp)
                        ) {

                            val songDrag = activeSongDrag()
                            items(
                                count = songs.itemCount,
                                key = { index ->
                                    if (index == songDrag?.to) {
                                        songDrag.song.id
                                    } else {
                                        val source = songDrag?.sourceIndex(index) ?: index
                                        songs.peek(source)?.id ?: source
                                    }
                                },
                                contentType = { "song" }
                            ) { index ->
                                val song = if (index == songDrag?.to) {
                                    songDrag.song
                                } else {
                                    songs[songDrag?.sourceIndex(index) ?: index]
                                }
                                val itemShape = getSegmentedItemShape(index, songs.itemCount)
                                
                                if (song != null) {
                                    val isSelected = selectedSongIds.contains(song.id)
                                    
                                    val rememberedOnMoreOptionsClick: (Song) -> Unit = remember(onMoreOptionsClick) {
                                        { songFromListItem -> onMoreOptionsClick(songFromListItem) }
                                    }
                                    
                                    val rememberedOnClick: () -> Unit = remember(song, isSelectionMode, showDragHandles) {
                                        if (showDragHandles) {
                                            {}
                                        } else if (isSelectionMode) {
                                            { onSongSelectionToggle(song) }
                                        } else {
                                            { playerViewModel.showAndPlaySongFromLibrary(song) }
                                        }
                                    }
                                    
                                    val rememberedOnLongPress: () -> Unit = remember(song, showDragHandles) {
                                        {
                                            if (!showDragHandles) {
                                                onSongLongPress(song)
                                                dragSelectState.onItemLongPressed(song)
                                            }
                                        }
                                    }

                                    val songItem: @Composable ((@Composable () -> Unit)?) -> Unit = { dragHandle ->
                                        LibraryPlaybackAwareSongItem(
                                            song = song,
                                            playerViewModel = playerViewModel,
                                            isSelected = isSelected,
                                            isSelectionMode = isSelectionMode,
                                            selectionIndex = if (isSelectionMode) getSelectionIndex(song.id) else null,
                                            customShape = itemShape,
                                            onLongPress = rememberedOnLongPress,
                                            dragHandle = dragHandle,
                                            showMoreOptionsButton = dragHandle == null,
                                            onMoreOptionsClick = rememberedOnMoreOptionsClick,
                                            onClick = rememberedOnClick
                                        )
                                    }
                                    if (showDragHandles) {
                                        ReorderableItem(state = reorderableState, key = song.id) {
                                            songItem {
                                                LibrarySongDragHandle(
                                                    // One move at a time: the next starts from the saved order.
                                                    enabled = songDrag == null || songDrag.song.id == song.id,
                                                    onDropped = onSongDropped,
                                                    onSendToEdge = { toTop -> onSongSentToEdge(song, index, toTop) }
                                                )
                                            }
                                        }
                                    } else {
                                        songItem(null)
                                    }
                                } else {
                                     EnhancedSongListItem(
                                        song = Song.emptySong(),
                                        isPlaying = false,
                                        isLoading = true,
                                        customShape = itemShape,
                                        isCurrentSong = false,
                                        onMoreOptionsClick = {},
                                        onClick = {}
                                     )
                                }
                            }
                        }
                        
                        val bottomPadding = if (hasCurrentSong)
                            bottomBarHeight + MiniPlayerHeight + 16.dp 
                        else 
                            bottomBarHeight + 16.dp

                        ExpressiveScrollBar(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 4.dp, top = 16.dp, bottom = bottomPadding),
                            listState = activeListState,
                            dragLabelProvider = songFastScrollLabelProvider
                        )
                    }
                }
            }
        }
    }
}

private const val SONG_DROP_SETTLE_MS = 1_500L

/**
 * Determines whether a list item is fully visible within the viewport, accounting for
 * [beforeContentPadding] (e.g. top bars) and [afterContentPadding] (e.g. floating mini-player
 * and bottom navigation bar).
 */
internal fun isItemFullyVisibleInViewport(
    itemOffset: Int,
    itemSize: Int,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    beforeContentPadding: Int = 0,
    afterContentPadding: Int = 0
): Boolean {
    val visibleStart = viewportStartOffset + beforeContentPadding
    val visibleEnd = viewportEndOffset - afterContentPadding
    if (visibleEnd <= visibleStart || itemSize <= 0) return false
    return itemOffset >= visibleStart && (itemOffset + itemSize) <= visibleEnd
}
