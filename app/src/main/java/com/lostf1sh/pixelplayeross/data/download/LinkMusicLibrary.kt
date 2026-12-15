package com.lostf1sh.pixelplayeross.data.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Where finished downloads live: a folder of their own inside the device's Music folder. */
@Singleton
internal class LinkMusicLibrary @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val resolver get() = context.contentResolver

    /** Copies [file] into the Music folder, where the library scan and every other app find it. */
    @Throws(IOException::class)
    fun add(file: File, stem: String): Uri {
        val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension) ?: "audio/*"
        val uri = resolver.insert(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "$stem.${file.extension}")
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, RELATIVE_PATH)
                // Hidden from everyone else until it is complete.
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        ) ?: throw IOException("MediaStore refused the new file")

        var published = false
        try {
            resolver.openOutputStream(uri, "w")?.use { output -> file.inputStream().use { it.copyTo(output) } }
                ?: throw IOException("Could not open the new file")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            published = true
        } finally {
            if (!published) remove(uri)
        }
        return uri
    }

    fun exists(uri: Uri): Boolean = runCatching {
        resolver.query(uri, arrayOf(MediaStore.Audio.Media._ID), null, null, null)?.use { it.moveToFirst() } == true
    }.getOrDefault(false)

    /** Returns false when the file is still there, as when another app has taken it over. */
    fun remove(uri: Uri): Boolean = runCatching { resolver.delete(uri, null, null) > 0 }.getOrDefault(false)

    companion object {
        private const val FOLDER_NAME = "PixelPlayer"
        val RELATIVE_PATH: String = "${Environment.DIRECTORY_MUSIC}/$FOLDER_NAME"
    }
}
