package com.lostf1sh.pixelplayeross.presentation.screens

import android.app.Presentation
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.ImageReader
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.map
import androidx.room.Room
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.lostf1sh.pixelplayeross.data.database.AlbumEntity
import com.lostf1sh.pixelplayeross.data.database.ArtistEntity
import com.lostf1sh.pixelplayeross.data.database.PixelPlayerDatabase
import com.lostf1sh.pixelplayeross.data.database.SongEntity
import com.lostf1sh.pixelplayeross.data.database.toSong
import com.lostf1sh.pixelplayeross.data.model.SortOption
import com.lostf1sh.pixelplayeross.data.repository.MusicRepository
import com.lostf1sh.pixelplayeross.presentation.components.FailedDownloadMenu
import com.lostf1sh.pixelplayeross.presentation.viewmodel.LibraryViewModel
import com.lostf1sh.pixelplayeross.presentation.viewmodel.PlayerViewModel
import com.lostf1sh.pixelplayeross.presentation.viewmodel.StablePlayerState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Drags songs for real, against a real database. Runs on a display of its own, not on the screen. */
@RunWith(AndroidJUnit4::class)
class LibrarySongDragTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, PixelPlayerDatabase::class.java)
        .addCallback(PixelPlayerDatabase.createRuntimeArtifactsCallback())
        .build()
    private val dao = database.musicDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val surface = ImageReader.newInstance(WIDTH, HEIGHT, PixelFormat.RGBA_8888, 2)
    private val display = context.getSystemService(DisplayManager::class.java)
        .createVirtualDisplay("song-drag-test", WIDTH, HEIGHT, 320, surface.surface, 0)

    private val owner = WindowOwner()
    private var window: Presentation? = null

    @After
    fun tearDown() {
        onMainThread {
            window?.dismiss()
            owner.stop()
        }
        scope.cancel()
        display.release()
        surface.close()
        database.close()
    }

    @Test
    fun draggingASong_savesTheOrderThatIsShown() {
        runBlocking { insertSongs() }
        val viewModel = mockk<PlayerViewModel>(relaxed = true) {
            every { stablePlayerState } returns MutableStateFlow(StablePlayerState())
            every { scrollToIndexEvent } returns MutableSharedFlow()
        }
        val songs = Pager(PagingConfig(pageSize = 50, enablePlaceholders = true, maxSize = 250)) {
            dao.getSongsPaginated(emptyList(), false, SortOption.SongCustomOrder.storageKey, 0)
        }.flow.map { page -> page.map { it.toSong() } }

        val library = libraryViewModel()
        show {
            val isReordering by library.isReorderingSongs.collectAsState()
            Column {
                if (isReordering) {
                    LibraryReorderRow(
                        onCancel = library::cancelReorderingSongs,
                        onDone = library::finishReorderingSongs
                    )
                } else {
                    Button(onClick = library::startReorderingSongs) { Text("Start") }
                }
                LibrarySongsTab(
                    songs = songs.collectAsLazyPagingItems(),
                    isLoading = false,
                    playerViewModel = viewModel,
                    bottomBarHeight = 0.dp,
                    onMoreOptionsClick = {},
                    isRefreshing = false,
                    onRefresh = {},
                    sortOption = SortOption.SongCustomOrder,
                    isReordering = isReordering,
                    onMoveSong = library::moveSong,
                    onMoveSongToEdge = library::moveSongToEdge
                )
            }
        }
        compose.waitUntil(10_000) { shownOrder().size == 5 }
        assertThat(shownOrder()).isEqualTo(listOf(1, 2, 3, 4, 5))

        assertThat(handleCount()).isEqualTo(0)
        click("Start")
        compose.waitUntil(5_000) { handleCount() == 5 }

        drag(position = 0, rows = 2)
        assertOrder(2, 3, 1, 4, 5)

        drag(position = 4, rows = -4)
        assertOrder(5, 2, 3, 1, 4)

        click("Done")
        compose.waitUntil(5_000) { handleCount() == 0 }
        assertOrder(5, 2, 3, 1, 4)

        // Cancelling takes back this time's moves, and none of those that were done before.
        click("Start")
        compose.waitUntil(5_000) { handleCount() == 5 }
        drag(position = 0, rows = 1)
        assertOrder(2, 5, 3, 1, 4)
        click("Cancel")
        compose.waitUntil(5_000) { handleCount() == 0 }
        assertOrder(5, 2, 3, 1, 4)

        // Tapping a handle instead of dragging it.
        click("Start")
        compose.waitUntil(5_000) { handleCount() == 5 }
        sendToEdge(position = 3, item = "Bring to front")
        assertOrder(1, 5, 2, 3, 4)
        sendToEdge(position = 0, item = "Send to back")
        assertOrder(5, 2, 3, 4, 1)
        click("Cancel")
        compose.waitUntil(5_000) { handleCount() == 0 }
        assertOrder(5, 2, 3, 1, 4)
    }

    @Test
    fun failedDownload_offersWhatCanBeDoneAboutIt() {
        val done = mutableListOf<String>()
        val opened = mutableListOf<Intent>()
        val recording = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) {
                opened += intent
            }
        }
        show {
            CompositionLocalProvider(LocalContext provides recording) {
                FailedDownloadMenu(
                    url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                    errorMessage = "Sign in to confirm your age",
                    onRetry = { done += "retry" },
                    onRemove = { done += "remove" }
                )
            }
        }
        fun choose(item: String) {
            compose.onNodeWithContentDescription("More options").performClick()
            compose.waitUntil(5_000) { isShown(item) }
            click(item)
            compose.waitUntil(5_000) { !isShown(item) }
        }

        choose("Retry")
        choose("Open link")
        choose("Share link")
        choose("Remove from list")

        assertThat(done).containsExactly("retry", "remove").inOrder()
        assertThat(opened.map { it.action }).containsExactly(Intent.ACTION_VIEW, Intent.ACTION_CHOOSER).inOrder()
        assertThat(opened.first().dataString).isEqualTo("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
    }

    @Test
    fun searching_showsMatchesAsTheyAreTyped() {
        runBlocking { insertSongs() }
        val played = mutableListOf<String>()
        val viewModel = mockk<PlayerViewModel>(relaxed = true) {
            every { stablePlayerState } returns MutableStateFlow(StablePlayerState())
        }
        val library = libraryViewModel()
        onMainThread { library.openSongSearch() }
        show {
            val query by library.songQuery.collectAsState()
            val found by library.songSearchResults.collectAsState()
            Column {
                query?.let {
                    LibrarySongSearchField(it, library::setSongQuery, library::closeSongSearch)
                }
                LibrarySearchInfoRow(count = found?.size)
                found?.let {
                    LibrarySongSearchResults(
                        songs = it, playerViewModel = viewModel, bottomBarHeight = 0.dp, isSelectionMode = false,
                        selectedSongIds = emptySet(), getSelectionIndex = { null },
                        onSongClick = { song -> played += song.id }, onSongLongPress = {},
                        onMoreOptionsClick = {}
                    )
                }
            }
        }
        compose.waitUntil(5_000) { isShown("Type a title, artist or album") }

        compose.onNode(hasSetTextAction()).performTextInput("song")
        compose.waitUntil(5_000) { isShown("5 songs found") }
        compose.onNode(hasSetTextAction()).performTextInput(" 3")
        compose.waitUntil(5_000) { isShown("1 song found") }
        click("Song 3")
        compose.waitUntil(5_000) { played == listOf("3") }

        compose.onNode(hasSetTextAction()).performTextInput("zzz")
        compose.waitUntil(5_000) { isShown("No songs match this.") }
        compose.onNodeWithContentDescription("Close search").performClick()
        compose.waitUntil(5_000) { library.songQuery.value == null && library.songSearchResults.value == null }
    }

    private fun sendToEdge(position: Int, item: String) {
        val handles = compose.onAllNodes(hasContentDescription("Drag handle"), useUnmergedTree = true)
        val index = handles.fetchSemanticsNodes().map { it.positionInRoot.y }
            .withIndex().sortedBy { it.value }[position].index
        handles[index].performTouchInput {
            down(center)
            up()
        }
        compose.waitUntil(5_000) { isShown(item) }
        click(item)
    }

    private fun libraryViewModel() = LibraryViewModel(
        mockk(relaxed = true),
        mockk<MusicRepository> {
            coEvery { getCustomSongPositions() } coAnswers { dao.getSongPositions() }
            coEvery { restoreCustomSongPositions(any()) } coAnswers { dao.restoreSongPositions(firstArg()) }
            coEvery { moveSongInCustomOrder(any(), any(), any()) } coAnswers {
                dao.moveSongInCustomOrder(firstArg(), secondArg(), thirdArg())
            }
            coEvery { moveSongToEdgeOfCustomOrder(any(), any()) } coAnswers {
                dao.moveSongToEdgeOfCustomOrder(firstArg(), secondArg())
            }
            every { searchSongs(any()) } answers {
                dao.searchSongs(firstArg(), emptyList(), false).map { found -> found.map { it.toSong() } }
            }
        }
    )

    private fun isShown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun click(text: String) {
        compose.onNodeWithText(text).performClick()
    }

    private fun handleCount() =
        compose.onAllNodes(hasContentDescription("Drag handle"), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun show(content: @Composable () -> Unit) = onMainThread {
        owner.start()
        window = Presentation(context, display.display).apply {
            setContentView(
                ComposeView(context).apply {
                    setViewTreeLifecycleOwner(owner)
                    setViewTreeSavedStateRegistryOwner(owner)
                    setContent(content)
                }
            )
            window!!.decorView.setViewTreeLifecycleOwner(owner)
            window!!.decorView.setViewTreeSavedStateRegistryOwner(owner)
            show()
        }
    }

    private fun onMainThread(block: () -> Unit) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private class WindowOwner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val savedState = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

        fun start() {
            savedState.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun stop() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }

    private fun drag(position: Int, rows: Int) {
        val handles = compose.onAllNodes(hasContentDescription("Drag handle"), useUnmergedTree = true)
        val tops = handles.fetchSemanticsNodes().map { it.positionInRoot.y }
        val rowHeight = tops.sorted().let { it[1] - it[0] }
        // Rows aren't necessarily composed from top to bottom.
        val index = tops.withIndex().sortedBy { it.value }[position].index
        handles[index].performTouchInput {
            down(center)
            val step = Offset(0f, rowHeight * rows * 1.1f / STEPS)
            repeat(STEPS) {
                advanceEventTime(30)
                moveBy(step)
            }
            advanceEventTime(300)
        }
        compose.waitForIdle()
        handles[index].performTouchInput { up() }
    }

    private fun assertOrder(vararg ids: Int) {
        val expected = ids.toList()
        // Shown at once, and still so once the saved order has replaced the dragged one.
        compose.waitUntil(5_000) { shownOrder() == expected }
        compose.waitUntil(5_000) { runBlocking { dao.getCustomSongOrder() } == expected.map(Int::toLong) }
        Thread.sleep(2_000)
        compose.waitForIdle()
        assertThat(shownOrder()).isEqualTo(expected)
    }

    private fun shownOrder(): List<Int> = (1..5)
        .mapNotNull { id ->
            compose.onAllNodesWithText("Song $id", useUnmergedTree = true).fetchSemanticsNodes()
                .firstOrNull()?.let { id to it.positionInRoot.y }
        }
        .sortedBy { it.second }
        .map { it.first }

    private suspend fun insertSongs() {
        val songs = (1L..5L).map { id ->
            SongEntity(
                id = id, title = "Song $id", artistName = "Artist", artistId = 1, albumName = "Album", albumId = 1,
                contentUriString = "content://songs/$id", albumArtUriString = null, duration = 1_000,
                genre = null, filePath = "/music/$id.mp3", parentDirectoryPath = "/music", dateAdded = 100 - id
            )
        }
        dao.insertMusicData(
            songs,
            listOf(
                AlbumEntity(
                    id = 1, title = "Album", artistName = "Artist", artistId = 1, albumArtUriString = null,
                    songCount = 5, dateAdded = 0, year = 2026
                )
            ),
            listOf(ArtistEntity(id = 1, name = "Artist", trackCount = 5))
        )
    }

    private companion object {
        const val WIDTH = 1080
        const val HEIGHT = 2200
        const val STEPS = 20
    }
}
