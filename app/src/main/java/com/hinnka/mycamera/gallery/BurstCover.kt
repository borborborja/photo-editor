package com.hinnka.mycamera.gallery

import java.io.DataInputStream
import java.io.File
import java.io.IOException

/** Run on an I/O dispatcher. Several JPEGs may have the same encoded length. */
internal fun findBurstCover(cover: File, frames: List<File>): File? {
    val size = cover.length()
    if (size == 0L) return null
    val left = ByteArray(32 * 1024)
    val right = ByteArray(left.size)
    return frames.firstOrNull { frame ->
        if (frame.length() != size) return@firstOrNull false
        try {
            DataInputStream(cover.inputStream()).use { original ->
                DataInputStream(frame.inputStream()).use { candidate ->
                    var remaining = size
                    while (remaining > 0) {
                        val count = minOf(left.size.toLong(), remaining).toInt()
                        original.readFully(left, 0, count)
                        candidate.readFully(right, 0, count)
                        // Both arrays keep identical tails from the preceding full block.
                        if (!left.contentEquals(right)) return@firstOrNull false
                        remaining -= count
                    }
                    original.read() == -1 && candidate.read() == -1
                }
            }
        } catch (_: IOException) {
            false
        }
    }
}

/** Stage both files on the same filesystem. A failed decode or write keeps the existing cover. */
internal fun replaceBurstCover(
    cover: File,
    thumbnail: File,
    frame: File,
    writeThumbnail: (File, File) -> Boolean,
): Boolean {
    if (!frame.isFile || frame.length() == 0L) return false
    val directory = requireNotNull(cover.parentFile)
    val staged = File.createTempFile("frame", ".jpg", directory)
    try {
        frame.inputStream().use { input -> staged.outputStream().use { input.copyTo(it) } }
        if (staged.length() != frame.length()) return false
        val preview = File.createTempFile("preview", ".jpg", directory)
        try {
            if (!writeThumbnail(staged, preview) || preview.length() == 0L) return false
            val backup = if (thumbnail.isFile) File.createTempFile("previous", ".jpg", directory) else null
            try {
                if (backup != null) thumbnail.copyTo(backup, overwrite = true)
                if (!preview.renameTo(thumbnail)) return false
                if (staged.renameTo(cover)) return true
                if (backup == null) thumbnail.delete() else backup.renameTo(thumbnail)
                return false
            } finally {
                backup?.delete()
            }
        } finally {
            preview.delete()
        }
    } finally {
        staged.delete()
    }
}
