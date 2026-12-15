package com.lostf1sh.pixelplayeross.data.download

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor
import androidx.core.graphics.scale
import com.kyant.taglib.Picture
import com.kyant.taglib.TagLib
import com.lostf1sh.pixelplayeross.data.image.ImageSignature
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.min

/** Writes tags and cover into a download: ID3v2 for MP3, MP4 atoms for M4A, Vorbis comments for Opus. */
internal object LinkAudioTagger {
    private const val MAX_COVER_SIZE_PX = 1200
    private const val COVER_JPEG_QUALITY = 92

    @Throws(IOException::class)
    fun write(file: File, metadata: LinkTrackMetadata, cover: ByteArray?) {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE).use { descriptor ->
            // TagLib closes the descriptor it is handed, so each call gets its own.
            val properties = HashMap(TagLib.getMetadata(descriptor.dup().detachFd())?.propertyMap ?: emptyMap())
            properties.putAll(tagsOf(metadata))
            if (!TagLib.savePropertyMap(descriptor.dup().detachFd(), properties)) {
                throw IOException("Could not write tags to ${file.name}")
            }

            if (cover == null) return
            TagLib.savePictures(
                descriptor.dup().detachFd(),
                arrayOf(
                    Picture(
                        data = cover,
                        description = "Front Cover",
                        pictureType = "Front Cover",
                        mimeType = ImageSignature.mimeType(cover) ?: "image/jpeg"
                    )
                )
            )
        }
    }

    internal fun tagsOf(metadata: LinkTrackMetadata): Map<String, Array<String>> = buildMap {
        fun tag(key: String, value: String?) {
            if (!value.isNullOrBlank()) put(key, arrayOf(value))
        }
        tag("TITLE", metadata.title)
        tag("ARTIST", metadata.artist)
        // A track without a known album files under its own title instead of "Unknown Album".
        tag("ALBUM", metadata.album ?: metadata.title)
        tag("DATE", metadata.year?.toString())
        // The song details sheet offers "Open source" for this tag.
        tag("SOURCE", metadata.sourceUrl)
        tag("MUSICBRAINZ_TRACKID", metadata.recordingMbid)
        tag("MUSICBRAINZ_ALBUMID", metadata.releaseMbid)
        tag("MUSICBRAINZ_ARTISTID", metadata.artistMbid)
    }

    /**
     * The middle square of a thumbnail as JPEG. Video thumbnails are 16:9; those of music uploads
     * hold the square album cover in the middle.
     */
    fun squareCover(thumbnail: File): ByteArray? {
        val source = BitmapFactory.decodeFile(thumbnail.path) ?: return null
        val side = min(source.width, source.height)
        val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val scaled = if (side > MAX_COVER_SIZE_PX) square.scale(MAX_COVER_SIZE_PX, MAX_COVER_SIZE_PX) else square
        return ByteArrayOutputStream().use { output ->
            if (scaled.compress(Bitmap.CompressFormat.JPEG, COVER_JPEG_QUALITY, output)) output.toByteArray() else null
        }
    }
}
