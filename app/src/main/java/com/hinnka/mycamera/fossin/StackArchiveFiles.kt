package com.hinnka.mycamera.fossin

import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

/** All package paths, including references inside the manifest, stay inside the project. */
internal object StackArchiveFiles {
    const val MANIFEST = "photo-editor-sidecar.json"
    const val MAX_MANIFEST_BYTES = 8L * 1024 * 1024

    const val MAX_BYTES = 512L * 1024 * 1024
    const val MAX_ENTRIES = 4096

    fun isProjectId(value: String): Boolean = runCatching {
        UUID.fromString(value).toString().equals(value, ignoreCase = true)
    }.getOrDefault(false)

    fun isSafePath(path: String): Boolean {
        val parts = path.split('/')
        return path.isNotBlank() && '\\' !in path && ':' !in path && '\u0000' !in path &&
            parts.none { it.isBlank() || it == "." || it == ".." } &&
            (path == MANIFEST || (parts.size >= 2 && parts.first() in setOf("original", "assets", "masks")))
    }

    fun resolve(directory: File, path: String): File {
        require(isSafePath(path)) { "Invalid package path" }
        val root = directory.canonicalFile
        return File(root, path).canonicalFile.also { file ->
            require(file.toPath().startsWith(root.toPath()) && file != root) { "Path escapes project" }
        }
    }

    fun extract(
        source: InputStream,
        directory: File,
        maxBytes: Long = MAX_BYTES,
        maxEntries: Int = MAX_ENTRIES,
    ) {
        val seen = mutableSetOf<String>()
        var total = 0L
        ZipInputStream(source).use { archive ->
            var entry = archive.nextEntry
            while (entry != null) {
                val path = if (entry.isDirectory) entry.name.removeSuffix("/") else entry.name
                require(seen.add(path) && seen.size <= maxEntries) { "Duplicate or excessive package entries" }
                if (entry.isDirectory) {
                    require(path in setOf("original", "assets", "masks") || isSafePath(path)) { "Invalid package directory" }
                    require(archive.read() == -1) { "Package directories cannot contain data" }
                } else {
                    val destination = resolve(directory, path)
                    destination.parentFile?.mkdirs()
                    val limit = if (path == MANIFEST) minOf(maxBytes - total, MAX_MANIFEST_BYTES) else maxBytes - total
                    var written = 0L
                    destination.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var count = archive.read(buffer)
                        while (count != -1) {
                            written += count
                            require(written <= limit) { "Package exceeds extraction limit" }
                            output.write(buffer, 0, count)
                            count = archive.read(buffer)
                        }
                    }
                    total += written
                }
                archive.closeEntry()
                entry = archive.nextEntry
            }
        }
    }
}
