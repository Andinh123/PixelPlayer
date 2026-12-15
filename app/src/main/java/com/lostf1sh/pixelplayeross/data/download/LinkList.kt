package com.lostf1sh.pixelplayeross.data.download

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The links of a text file that has one on each line.
 *
 * @property links in file order, each track once.
 * @property playlistCount links that are whole playlists, which can't be downloaded.
 * @property unreadableLineCount lines with something on them, but no web link.
 */
data class LinkList(val links: List<SharedLink>, val playlistCount: Int, val unreadableLineCount: Int) {

    companion object {
        fun parse(text: String): LinkList {
            val perLine = text.removePrefix("\uFEFF").lineSequence()
                .filter { it.isNotBlank() }
                .map(SharedLink::parseAll)
                .toList()
            val (playlists, tracks) = perLine.flatten().distinctBy { it.sourceKey }.partition { it.isPlaylist }
            return LinkList(tracks, playlists.size, perLine.count { it.isEmpty() })
        }
    }
}

class LinkListReader @Inject constructor(@param:ApplicationContext private val context: Context) {

    /** @throws IOException when [uri] can't be read, or is far too big to be a list of links. */
    suspend fun read(uri: Uri): LinkList = withContext(Dispatchers.IO) {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { it.readAtMost(MAX_BYTES) }
        } catch (error: SecurityException) {
            throw IOException("No access to $uri", error)
        } ?: throw IOException("Could not open $uri")
        LinkList.parse(bytes.toString(charsetOf(bytes)))
    }

    internal companion object {
        const val MAX_BYTES = 1024 * 1024

        /** Windows tools, PowerShell's ">" among them, like to write text files as UTF-16. */
        fun charsetOf(bytes: ByteArray): Charset = when {
            bytes.size < 2 -> Charsets.UTF_8
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> Charsets.UTF_16LE
            bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }

        private fun InputStream.readAtMost(limit: Int): ByteArray {
            val result = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = read(buffer)
                if (count < 0) return result.toByteArray()
                if (result.size() + count > limit) throw IOException("The file is too big for a list of links")
                result.write(buffer, 0, count)
            }
        }
    }
}
