package com.lostf1sh.pixelplayeross.data.image

import java.io.File

/** Recognises image files by their leading bytes rather than by extension or declared type. */
internal object ImageSignature {

    private const val SIGNATURE_BYTES = 12

    /** Whether [file] holds an image (not an empty file or some other body saved as one). */
    fun isImage(file: File): Boolean =
        file.isFile && file.length() > 0L && mimeType(file) != null

    /** MIME type of the image in [file], read from its signature, or null if it is not an image. */
    fun mimeType(file: File): String? = mimeType(readSignature(file))

    internal fun mimeType(header: ByteArray): String? {
        fun matches(offset: Int, vararg expected: Int): Boolean =
            header.size >= offset + expected.size &&
                expected.indices.all { header[offset + it].toInt() and 0xFF == expected[it] }

        return when {
            matches(0, 0xFF, 0xD8, 0xFF) -> "image/jpeg"
            matches(0, 0x89, 0x50, 0x4E, 0x47) -> "image/png"
            matches(0, 0x47, 0x49, 0x46, 0x38) -> "image/gif" // GIF8
            matches(0, 0x52, 0x49, 0x46, 0x46) && matches(8, 0x57, 0x45, 0x42, 0x50) -> "image/webp" // RIFF....WEBP
            // ISO-BMFF ftyp box; the major brand tells AVIF from HEIF.
            matches(4, 0x66, 0x74, 0x79, 0x70) ->
                if (matches(8, 0x61, 0x76, 0x69, 0x66) || matches(8, 0x61, 0x76, 0x69, 0x73)) "image/avif" else "image/heif"
            matches(0, 0x42, 0x4D) -> "image/bmp"
            else -> null
        }
    }

    private fun readSignature(file: File): ByteArray = runCatching {
        file.inputStream().use { input ->
            val buffer = ByteArray(SIGNATURE_BYTES)
            var read = 0
            while (read < SIGNATURE_BYTES) {
                val count = input.read(buffer, read, SIGNATURE_BYTES - read)
                if (count < 0) break
                read += count
            }
            buffer.copyOf(read)
        }
    }.getOrDefault(ByteArray(0))
}
