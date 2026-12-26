package com.hinnka.mycamera.fossin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.ui.graphics.Color
import androidx.core.net.toUri
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val FOSSIN_STACK_PROJECTS_DIRECTORY = "fossin-stack-projects"
private const val FOSSIN_STACK_SCHEMA_VERSION = 6
private const val FOSSIN_STACK_PREVIOUS_SCHEMA_VERSION = 2

internal object StackProjectStore {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val writeMutex = Mutex()

    fun newId(): String = UUID.randomUUID().toString()

    /** Decode, re-render and export exactly the same bytes even if a provider moves the file. */
    suspend fun pinOriginal(context: Context, id: String, uri: Uri): Uri =
        withContext(Dispatchers.IO) {
            val directory = projectDirectory(context, id)
            check(directory.mkdirs()) { "Cannot create a new project" }
            val raw =
                FossinRawImportSupport.inspect(
                    displayName(context, uri),
                    runCatching { context.contentResolver.getType(uri) }.getOrNull(),
                )
            val extension = extensionFor(context, uri, if (raw.isRawCandidate) "raw" else "jpg")
            val original = File(directory, "original.$extension")
            copyStackUri(context, uri, original)
            Uri.fromFile(original)
        }

    suspend fun save(
        context: Context,
        projectId: String,
        sourceUri: Uri,
        operations: List<StackOperation>,
        rawDevelop: RawDevelopState? = null,
        panorama: Panorama360Metadata? = null,
        title: String? = null,
    ): Boolean = writeMutex.withLock {
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching {
                    val directory = projectDirectory(context, projectId).apply { mkdirs() }
                    val existing = readManifest(directory, summaryOnly = true)
                    require(existing != null || !File(directory, StackArchiveFiles.MANIFEST).exists())
                    require(existing == null || existing.isSupportedStackSchema())
                    val originalName =
                        existing?.string("originalFile") ?: "original.${extensionFor(context, sourceUri, "jpg")}"
                    val original = originalFile(directory, originalName)
                    if (!original.isFile) copyStackUri(context, sourceUri, original)
                    val serialized = JsonArray()
                    require(operations.map { it.id }.toSet().size == operations.size) { "Duplicate operation IDs" }
                    operations.forEach { operation ->
                        require(StackArchiveFiles.isProjectId(operation.id)) { "Invalid operation ID" }
                        val operationDir = File(directory, "assets")
                        val lutName =
                            copyStackAsset(context, operationDir, operation.state.lutUri, "${operation.id}-look", "cube")
                        val overlayName =
                            copyStackAsset(
                                context,
                                operationDir,
                                operation.state.overlayUri,
                                "${operation.id}-overlay",
                                "jpg",
                            )
                        val storedState =
                            operation.state.copy(
                                lut = null,
                                lutUri = lutName?.let { Uri.fromFile(File(operationDir, it)).toString() },
                                overlayUri = overlayName?.let { Uri.fromFile(File(operationDir, it)).toString() },
                            )
                        val item =
                            JsonObject().apply {
                                addProperty("id", operation.id)
                                addProperty("tool", operation.tool.name)
                                addProperty("type", operation.type.name)
                                addProperty("payloadVersion", operation.payloadVersion)
                                addProperty("enabled", operation.enabled)
                                operation.preset?.let { addProperty("preset", it) }
                                add("state", storedState.encodeState())
                                operation.mask?.let { mask ->
                                    val path = maskFileName(mask)
                                    val file = File(directory, path)
                                    if (!file.isFile) writeStackMask(file, mask)
                                    add(
                                        "mask",
                                        JsonObject().apply {
                                            addProperty("file", path)
                                            addProperty("inverted", mask.inverted)
                                            addProperty("feather", mask.feather)
                                        },
                                    )
                                }
                            }
                        serialized.add(item)
                    }
                    val manifest =
                        JsonObject().apply {
                            addProperty("schemaVersion", FOSSIN_STACK_SCHEMA_VERSION)
                            addProperty("id", projectId)
                            addProperty("title", existing?.string("title") ?: title ?: displayName(context, sourceUri))
                            addProperty("updatedAt", System.currentTimeMillis())
                            addProperty("originalFile", originalName)
                            add("source", rawSourceJson(rawDevelop))
                            panorama?.let { value ->
                                add(
                                    "panorama",
                                    JsonObject().apply {
                                        addProperty("fullWidth", value.fullWidth)
                                        addProperty("fullHeight", value.fullHeight)
                                        addProperty("croppedWidth", value.croppedWidth)
                                        addProperty("croppedHeight", value.croppedHeight)
                                        addProperty("croppedLeft", value.croppedLeft)
                                        addProperty("croppedTop", value.croppedTop)
                                        value.initialHeadingDegrees?.let { addProperty("initialHeadingDegrees", it) }
                                    },
                                )
                            }
                            add("operations", serialized)
                        }
                    writeManifest(directory, manifest)
                    true
                }
                .getOrDefault(false)
        }
    }

    suspend fun load(context: Context, projectId: String): StackProject? = writeMutex.withLock {
        withContext(Dispatchers.IO) { readProject(context, projectId) }
    }

    private fun readProject(context: Context, projectId: String): StackProject? = runCatching {
        val directory = projectDirectory(context, projectId)
        val manifest = readManifest(directory) ?: return@runCatching null
        if (!manifest.isSupportedStackSchema()) return@runCatching null
        val original = projectOriginal(directory, manifest) ?: return@runCatching null
        val ids = mutableSetOf<String>()
        val operations =
            manifest.checkedOperations().map { value ->
                val item = value.asJsonObject
                val id = requireNotNull(item.string("id"))
                require(StackArchiveFiles.isProjectId(id) && ids.add(id)) { "Invalid operation ID" }
                val state = item.decodeState()
                listOfNotNull(state.overlayUri, state.lutUri).forEach { localAsset(directory, it) }
                val mask =
                    item.getAsJsonObject("mask")?.let { maskJson ->
                        val path = requireNotNull(maskJson.string("file"))
                        require(path.startsWith("masks/"))
                        requireNotNull(
                            readStackMask(
                                StackArchiveFiles.resolve(directory, path),
                                maskJson.bool("inverted", false),
                                maskJson.float("feather", 0.08f),
                            )
                        )
                    }
                val tool = enumValueOf<StackTool>(requireNotNull(item.string("tool")))
                StackOperation(
                    id = id,
                    tool = tool,
                    type = tool.operationType,
                    payloadVersion = item.int("payloadVersion").coerceAtLeast(1).also { require(it == 1) },
                    state = state,
                    preset = item.string("preset"),
                    enabled = item.bool("enabled", true),
                    mask = mask,
                )
            }
        StackProject(
            projectId,
            Uri.fromFile(original),
            manifest.string("title") ?: original.name,
            operations,
            manifest.rawDevelop(),
            manifest.panorama(),
        )
    }
        .getOrNull()

    private fun projectOriginal(directory: File, manifest: JsonObject): File? {
        val name = manifest.string("originalFile") ?: return null
        return originalFile(directory, name).takeIf { it.isFile && it.length() > 0 }
    }

    private fun originalFile(directory: File, name: String): File {
        // Older local projects used a flat original.ext, imported ones use original/<name>.
        return if (name.startsWith("original/")) StackArchiveFiles.resolve(directory, name)
        else {
            require(Regex("original[.][a-zA-Z0-9]{1,8}").matches(name))
            File(directory, name)
        }
    }

    private fun localAsset(directory: File, value: String): File {
        val uri = value.toUri()
        require(uri.scheme == "file")
        val file = File(requireNotNull(uri.path)).canonicalFile
        val assets = File(directory, "assets").canonicalFile
        require(file.isFile && file.toPath().startsWith(assets.toPath())) { "Missing project asset" }
        return file
    }

    private fun JsonObject.checkedOperations(): JsonArray {
        val items = requireNotNull(getAsJsonArray("operations"))
        require(items.size() <= 1024 && items.count { it.asJsonObject.has("mask") } <= 128)
        return items
    }

    private fun JsonObject.decodeState(): EditorState =
        requireNotNull(get("state")?.let(::decodeBundle)?.let(editorStateSaver::restore)) { "Invalid edit state" }

    private fun EditorState.encodeState(): JsonObject =
        encodeBundle(requireNotNull(with(editorStateSaver) { FossinProjectSaverScope.save(this@encodeState) }))

    suspend fun list(context: Context): List<StackProjectSummary> = writeMutex.withLock {
        withContext(Dispatchers.IO) {
            root(context)
                .listFiles()
                ?.asSequence()
                ?.filter(File::isDirectory)
                ?.mapNotNull { directory ->
                    runCatching {
                        if (!StackArchiveFiles.isProjectId(directory.name)) return@runCatching null
                        val manifest = readManifest(directory, summaryOnly = true) ?: return@runCatching null
                        if (!manifest.isSupportedStackSchema()) return@runCatching null
                        val original = projectOriginal(directory, manifest) ?: return@runCatching null
                        val preview = File(directory, "preview.jpg").takeIf { it.isFile }
                        StackProjectSummary(
                            id = directory.name,
                            previewUri = preview?.let(Uri::fromFile),
                            uri = Uri.fromFile(original),
                            title = manifest.string("title") ?: original.name,
                            updatedAt = manifest.long("updatedAt", original.lastModified()),
                            rawDevelop = manifest.rawDevelop(),
                            panorama = manifest.panorama(),
                        )
                    }
                        .getOrNull()
                }
                ?.sortedByDescending(StackProjectSummary::updatedAt)
                ?.toList()
                .orEmpty()
        }
    }

    /**
     * Writes a portable, editable package. The rendered JPEG is deliberately not included here: the package is the
     * immutable original plus the complete operation stack, masks and the local LUT/overlay assets required to render it
     * again.
     */
    suspend fun exportArchive(context: Context, projectId: String, destination: Uri): Boolean = writeMutex.withLock {
        withContext(Dispatchers.IO) {
            writeArchive(context, projectId, destination)
        }
    }

    private fun writeArchive(context: Context, projectId: String, destination: Uri): Boolean = runCatching {
        val directory = projectDirectory(context, projectId)
        val manifest = readManifest(directory) ?: return@runCatching false
        val original = projectOriginal(directory, manifest) ?: return@runCatching false
        val portableManifest =
            manifest.deepCopy().apply {
                addProperty("archiveFormat", "photo-editor-stack-package")
                addProperty("schemaVersion", FOSSIN_STACK_SCHEMA_VERSION)
                addProperty("originalFile", "original/${original.name}")
                add(
                    "archiveAssets",
                    JsonObject().apply {
                        addProperty("original", "original/${original.name}")
                        addProperty("operations", StackArchiveFiles.MANIFEST)
                        addProperty("masks", "masks/")
                        addProperty("assets", "assets/")
                    },
                )
            }
        // Only include files in the current snapshot. Older assets may still be needed by
        // Undo, but must never appear in a package that the user shares with someone else.
        val entries = linkedMapOf("original/${original.name}" to original)
        portableManifest.checkedOperations().forEach { value ->
            val operation = value.asJsonObject
            val state = operation.decodeState()
            fun portableAsset(value: String?): String? = value?.let {
                val file = localAsset(directory, it)
                val path = file.relativeTo(directory.canonicalFile).invariantSeparatorsPath
                require(StackArchiveFiles.isSafePath(path))
                entries[path] = file
                path
            }
            val portable =
                state.copy(lut = null, lutUri = portableAsset(state.lutUri), overlayUri = portableAsset(state.overlayUri))
            operation.add("state", portable.encodeState())
            operation.getAsJsonObject("mask")?.let { mask ->
                val path = requireNotNull(mask.string("file"))
                require(path.startsWith("masks/"))
                entries[path] = StackArchiveFiles.resolve(directory, path).also { require(it.isFile) }
            }
        }
        val text = gson.toJson(portableManifest)
        val manifestSize = text.toByteArray().size
        require(manifestSize <= StackArchiveFiles.MAX_MANIFEST_BYTES && entries.size < StackArchiveFiles.MAX_ENTRIES)
        require(entries.values.sumOf { it.length() } + manifestSize <= StackArchiveFiles.MAX_BYTES)
        context.contentResolver.openOutputStream(destination, "wt")?.use { output ->
            ZipOutputStream(output.buffered()).use { archive ->
                putStackText(archive, text, StackArchiveFiles.MANIFEST)
                entries.forEach { (path, file) -> putStackFile(archive, file, path) }
            }
        } ?: return@runCatching false
        true
    }
        .getOrDefault(false)

    /** Imports a portable stack package without trusting ZIP paths or persisted source URIs. */
    suspend fun importArchive(context: Context, source: Uri): StackProject? = writeMutex.withLock {
        withContext(Dispatchers.IO) {
            val importedId = newId()
            val directory = projectDirectory(context, importedId)
            runCatching {
                directory.mkdirs()
                openUriStream(context, source)?.use { stream ->
                    StackArchiveFiles.extract(stream, directory)
                } ?: throw FileNotFoundException(source.toString())

                val manifestFile = File(directory, StackArchiveFiles.MANIFEST)
                val manifest =
                    runCatching { JsonParser.parseString(manifestFile.readText()).asJsonObject }.getOrNull()
                        ?: throw IllegalArgumentException("Missing project sidecar")
                if (!manifest.isSupportedStackSchema()) {
                    throw IllegalArgumentException("Unsupported project version")
                }
                val originalName = manifest.string("originalFile") ?: throw IllegalArgumentException("Missing original")
                if (!originalName.startsWith("original/") || !StackArchiveFiles.resolve(directory, originalName).isFile) {
                    throw IllegalArgumentException("Missing original image")
                }
                manifest.addProperty("id", importedId)
                manifest.addProperty("schemaVersion", FOSSIN_STACK_SCHEMA_VERSION)
                val operationIds = mutableSetOf<String>()
                manifest.checkedOperations().forEach { value ->
                    val operation = value.asJsonObject
                    val operationId = operation.string("id") ?: throw IllegalArgumentException("Missing operation ID")
                    require(StackArchiveFiles.isProjectId(operationId) && operationIds.add(operationId)) {
                        "Invalid operation ID"
                    }
                    operation.getAsJsonObject("mask")?.let { mask ->
                        val path = mask.string("file") ?: throw IllegalArgumentException("Missing mask path")
                        require(path.startsWith("masks/") && StackArchiveFiles.resolve(directory, path).isFile) {
                            "Invalid mask path"
                        }
                    }
                    val state = operation.decodeState()
                    fun resolveAsset(valueToResolve: String?): String? {
                        if (valueToResolve == null) return null
                        require(valueToResolve.startsWith("assets/")) { "Invalid asset path" }
                        val file = StackArchiveFiles.resolve(directory, valueToResolve)
                        require(file.isFile) { "Missing project asset" }
                        return Uri.fromFile(file).toString()
                    }
                    val restored =
                        state.copy(
                            lut = null,
                            lutUri = resolveAsset(state.lutUri),
                            overlayUri = resolveAsset(state.overlayUri),
                        )
                    operation.add("state", restored.encodeState())
                }
                writeManifest(directory, manifest)
                readProject(context, importedId) ?: throw IllegalArgumentException("Invalid project")
            }
                .onFailure { directory.deleteRecursively() }
                .getOrNull()
        }
    }

    suspend fun writePreview(context: Context, projectId: String, bitmap: Bitmap) = writeMutex.withLock {
        withContext(Dispatchers.IO) {
            val directory = projectDirectory(context, projectId)
            if (!directory.exists()) return@withContext
            val preview = scaledPreviewBitmap(bitmap, 512)
            try {
                writeStackFile(File(directory, "preview.jpg")) {
                    check(preview.compress(Bitmap.CompressFormat.JPEG, 88, it))
                }
            } finally {
                if (preview !== bitmap) preview.recycle()
            }
        }
    }

    suspend fun rename(context: Context, projectId: String, title: String): Boolean = writeMutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                    val directory = projectDirectory(context, projectId)
                    val manifest = requireNotNull(readManifest(directory))
                    require(manifest.isSupportedStackSchema() && title.isNotBlank())
                    manifest.addProperty("title", title.trim())
                    writeManifest(directory, manifest)
                    true
                }
                .getOrDefault(false)
        }
    }

    suspend fun delete(context: Context, projectId: String): Boolean = writeMutex.withLock {
        withContext(Dispatchers.IO) {
            StackArchiveFiles.isProjectId(projectId) && projectDirectory(context, projectId).deleteRecursively()
        }
    }

    private fun root(context: Context) = File(context.filesDir, FOSSIN_STACK_PROJECTS_DIRECTORY)

    private fun projectDirectory(context: Context, id: String): File {
        require(StackArchiveFiles.isProjectId(id)) { "Invalid project ID" }
        return File(root(context), id)
    }

    /** The library and autosave need the header, never the undo payload of every project. */
    private fun readManifest(directory: File, summaryOnly: Boolean = false): JsonObject? = runCatching {
        val file = File(directory, StackArchiveFiles.MANIFEST)
        if (!file.isFile || file.length() !in 1..StackArchiveFiles.MAX_MANIFEST_BYTES) return@runCatching null
        file.bufferedReader().use { input ->
            if (!summaryOnly) return@use JsonParser.parseReader(input).asJsonObject
            val reader = JsonReader(input)
            val summary = JsonObject()
            reader.beginObject()
            while (reader.hasNext()) {
                when (val key = reader.nextName()) {
                    "schemaVersion",
                    "originalFile",
                    "title",
                    "updatedAt",
                    "source",
                    "panorama" -> summary.add(key, JsonParser.parseReader(reader))
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            require(reader.peek() == JsonToken.END_DOCUMENT)
            summary
        }
    }
        .getOrNull()

    private fun copyStackUri(context: Context, source: Uri, destination: File) {
        destination.parentFile?.mkdirs()
        openUriStream(context, source)?.use { input ->
            writeStackFile(destination) { input.copyTo(it) }
        } ?: throw FileNotFoundException(source.toString())
    }

    private fun copyStackAsset(
        context: Context,
        directory: File,
        source: String?,
        base: String,
        fallback: String,
    ): String? {
        val uri = source?.let(Uri::parse) ?: return null
        if (uri.scheme == "file") {
            val local = File(requireNotNull(uri.path)).canonicalFile
            if (local.toPath().startsWith(directory.canonicalFile.toPath())) {
                require(local.isFile)
                return local.relativeTo(directory.canonicalFile).invariantSeparatorsPath
            }
        }
        // Never overwrite an earlier snapshot before the new manifest has committed.
        val name = "$base-${newId()}.${extensionFor(context, uri, fallback)}"
        copyStackUri(context, uri, File(directory, name))
        return name
    }

    /**
     * Copy before decoding while the picker grant is valid. Only the new file belongs to this request. Validation failure
     * or cancellation must leave sources and previous layers intact.
     */
    suspend fun <T : Any> importAsset(
        context: Context,
        projectId: String,
        uri: Uri,
        fallback: String,
        decode: suspend (Uri) -> T,
    ): T {
        var pending: File? = null
        try {
            return withContext(Dispatchers.IO) {
                val assets = File(projectDirectory(context, projectId), "assets")
                val file = File(assets, "import-${newId()}.${extensionFor(context, uri, fallback)}")
                pending = file
                writeMutex.withLock { copyStackUri(context, uri, file) }
                decode(Uri.fromFile(file))
            }
        } catch (failure: Throwable) {
            withContext(NonCancellable + Dispatchers.IO) { pending?.delete() }
            throw failure
        }
    }

    private fun maskFileName(mask: StackMask): String {
        require(mask.width <= STACK_MASK_EDGE && mask.height <= STACK_MASK_EDGE)
        val digest = MessageDigest.getInstance("SHA-256").digest(mask.alpha)
        val key =
            android.util.Base64.encodeToString(
                digest,
                android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING,
            )
        return "masks/${mask.width}x${mask.height}-$key.png"
    }

    private fun writeStackMask(destination: File, mask: StackMask) {
        destination.parentFile?.mkdirs()
        val pixels =
            IntArray(mask.width * mask.height) { index ->
                val alpha = mask.alpha[index].toInt() and 0xff
                android.graphics.Color.argb(alpha, 255, 255, 255)
            }
        Bitmap.createBitmap(pixels, mask.width, mask.height, Bitmap.Config.ARGB_8888).use { bitmap ->
            writeStackFile(destination) { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        }
    }

    private fun readStackMask(file: File, inverted: Boolean, feather: Float): StackMask? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        require(bounds.outWidth in 1..STACK_MASK_EDGE && bounds.outHeight in 1..STACK_MASK_EDGE) { "Invalid mask size" }
        val bitmap = BitmapFactory.decodeFile(file.path) ?: return@runCatching null
        try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            StackMask(
                ByteArray(pixels.size) { index -> android.graphics.Color.alpha(pixels[index]).toByte() },
                bitmap.width,
                bitmap.height,
                inverted,
                feather,
            )
        } finally {
            bitmap.recycle()
        }
    }
        .getOrNull()

    private fun writeManifest(directory: File, manifest: JsonObject) {
        manifest.checkedOperations()
        val contents = gson.toJson(manifest).toByteArray(Charsets.UTF_8)
        require(contents.size <= StackArchiveFiles.MAX_MANIFEST_BYTES)
        writeStackFile(File(directory, StackArchiveFiles.MANIFEST)) { it.write(contents) }
    }

    private fun writeStackFile(destination: File, write: (FileOutputStream) -> Unit) {
        val atomic = AtomicFile(destination)
        val output = atomic.startWrite()
        try {
            write(output)
            atomic.finishWrite(output)
        } catch (error: Throwable) {
            atomic.failWrite(output)
            throw error
        }
    }

    private fun putStackFile(archive: ZipOutputStream, file: File, path: String) {
        archive.putNextEntry(ZipEntry(path))
        FileInputStream(file).use { it.copyTo(archive) }
        archive.closeEntry()
    }

    private fun putStackText(archive: ZipOutputStream, contents: String, path: String) {
        archive.putNextEntry(ZipEntry(path))
        archive.write(contents.toByteArray(Charsets.UTF_8))
        archive.closeEntry()
    }

    private fun rawSourceJson(rawDevelop: RawDevelopState?): JsonObject =
        JsonObject().apply {
            addProperty("kind", if (rawDevelop == null) "raster" else "raw")
            rawDevelop?.let { raw ->
                add(
                    "develop",
                    JsonObject().apply {
                        addProperty("engine", raw.engine.name)
                        addProperty("whiteBalanceMode", raw.whiteBalanceMode.name)
                        addProperty("temperature", raw.temperature)
                        addProperty("tint", raw.tint)
                        addProperty("exposure", raw.exposure)
                        addProperty("highlights", raw.highlights)
                        addProperty("shadows", raw.shadows)
                        addProperty("blackPoint", raw.blackPoint)
                        addProperty("whitePoint", raw.whitePoint)
                        addProperty("denoise", raw.denoise)
                        addProperty("sharpening", raw.sharpening)
                    },
                )
            }
        }

    private fun JsonObject.rawDevelop(): RawDevelopState? {
        val source = getAsJsonObject("source") ?: return null
        if (source.string("kind") != "raw") return null
        val develop = source.getAsJsonObject("develop") ?: return RawDevelopState()
        return RawDevelopState(
            engine = RawEngine.entries.firstOrNull { it.name == develop.string("engine") } ?: RawEngine.Auto,
            whiteBalanceMode =
                develop.string("whiteBalanceMode")?.let { value ->
                    runCatching { enumValueOf<RawWhiteBalanceMode>(value) }.getOrNull()
                } ?: RawWhiteBalanceMode.AsShot,
            temperature = develop.float("temperature", 0f).coerceIn(-1f, 1f),
            tint = develop.float("tint", 0f).coerceIn(-1f, 1f),
            exposure = develop.float("exposure", 0f).coerceIn(-4f, 4f),
            highlights = develop.float("highlights", 0f).coerceIn(-1f, 1f),
            shadows = develop.float("shadows", 0f).coerceIn(-1f, 1f),
            blackPoint = develop.float("blackPoint", 0f).coerceIn(-1f, 1f),
            whitePoint = develop.float("whitePoint", 0f).coerceIn(-1f, 1f),
            denoise = develop.float("denoise", 0.2f).coerceIn(0f, 1f),
            sharpening = develop.float("sharpening", 0.12f).coerceIn(0f, 1f),
        )
    }

    private fun JsonObject.panorama(): Panorama360Metadata? {
        val panorama = getAsJsonObject("panorama") ?: return null
        val fullWidth = panorama.int("fullWidth")
        val fullHeight = panorama.int("fullHeight")
        if (fullWidth <= 0 || fullHeight <= 0) return null
        return Panorama360Metadata(
                fullWidth = fullWidth,
                fullHeight = fullHeight,
                croppedWidth = panorama.int("croppedWidth").takeIf { it > 0 } ?: fullWidth,
                croppedHeight = panorama.int("croppedHeight").takeIf { it > 0 } ?: fullHeight,
                croppedLeft = panorama.int("croppedLeft"),
                croppedTop = panorama.int("croppedTop"),
                initialHeadingDegrees =
                    panorama
                        .get("initialHeadingDegrees")
                        ?.takeUnless { it.isJsonNull }
                        ?.asFloat
                        ?.also { require(it.isFinite()) },
            )
            .takeIf { it.isEquirectangular }
    }

    private fun JsonObject.isSupportedStackSchema(): Boolean =
        int("schemaVersion") in FOSSIN_STACK_PREVIOUS_SCHEMA_VERSION..FOSSIN_STACK_SCHEMA_VERSION

    private fun JsonObject.string(key: String): String? = get(key)?.takeUnless { it.isJsonNull }?.asString

    private fun JsonObject.int(key: String): Int = runCatching { get(key).asInt }.getOrDefault(0)

    private fun JsonObject.long(key: String, fallback: Long): Long = runCatching { get(key).asLong }.getOrDefault(fallback)

    private fun JsonObject.float(key: String, fallback: Float): Float = runCatching {
        get(key).asFloat
    }
        .getOrDefault(fallback)
        .also { require(it.isFinite()) }

    private fun JsonObject.bool(key: String, fallback: Boolean): Boolean = runCatching {
        get(key).asBoolean
    }
        .getOrDefault(fallback)
}

private fun Bitmap.use(block: (Bitmap) -> Unit) {
    try {
        block(this)
    } finally {
        if (!isRecycled) recycle()
    }
}
