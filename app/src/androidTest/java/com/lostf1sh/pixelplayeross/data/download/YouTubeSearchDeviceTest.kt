package com.lostf1sh.pixelplayeross.data.download

import android.content.Context
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** Asks YouTube for real, so it needs a network connection that YouTube isn't limiting. */
@RunWith(AndroidJUnit4::class)
class YouTubeSearchDeviceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun aSearchFindsAVideoWhoseSoundPlays(): Unit = runBlocking {
        val youTube = YouTubeSearch(YtDlpEngine(context))

        val videos = youTube.search("me at the zoo jawed")
        Log.i(TAG, "found ${videos.size}: ${videos.take(3)}")
        assertThat(videos.size).isGreaterThan(5)
        assertThat(videos.all { it.title.isNotEmpty() && it.durationMs > 0 }).isTrue()

        val url = youTube.audioUrl(videos.first())
        Log.i(TAG, "address on ${url.substringAfter("//").substringBefore('/')}")

        val ready = CountDownLatch(1)
        var failure: PlaybackException? = null
        lateinit var player: ExoPlayer
        val main = InstrumentationRegistry.getInstrumentation()
        main.runOnMainSync {
            player = ExoPlayer.Builder(context).build().apply {
                volume = 0f
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) ready.countDown()
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        failure = error
                        ready.countDown()
                    }
                })
                setMediaItem(MediaItem.fromUri(url))
                prepare()
                play()
            }
        }
        val started = ready.await(30, TimeUnit.SECONDS)
        Thread.sleep(2_000)
        var position = 0L
        main.runOnMainSync {
            position = player.currentPosition
            player.release()
        }
        assertWithMessage("player error ${failure?.errorCodeName}").that(failure).isNull()
        assertThat(started).isTrue()
        assertThat(position).isGreaterThan(500L)
    }

    private companion object {
        const val TAG = "YouTubeSearchTest"
    }
}
