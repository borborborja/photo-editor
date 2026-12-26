package com.hinnka.mycamera.fossin

import android.content.Context
import androidx.core.content.edit
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.hinnka.mycamera.R
import java.util.UUID

/** A tiny local MRU list keeps the tools a photographer actually uses one tap away. */
internal object StackToolUsageStore {
    private const val PREFERENCES = "fossin_stack_tool_usage"
    private const val KEY_RECENT = "recent"
    private const val KEY_FAVORITES = "favorites"
    private const val MAX_RECENT = 8

    fun recent(context: Context): List<StackTool> =
        context
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(KEY_RECENT, "")
            .orEmpty()
            .split(',')
            .mapNotNull { name -> runCatching { enumValueOf<StackTool>(name) }.getOrNull() }
            .distinct()
            .take(MAX_RECENT)

    fun record(context: Context, tool: StackTool) {
        val next = (listOf(tool) + recent(context)).distinct().take(MAX_RECENT)
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit {
            putString(KEY_RECENT, next.joinToString(",") { it.name })
        }
    }

    fun favorites(context: Context): List<StackTool> =
        context
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(KEY_FAVORITES, "")
            .orEmpty()
            .split(',')
            .mapNotNull { name -> runCatching { enumValueOf<StackTool>(name) }.getOrNull() }
            .distinct()

    fun toggleFavorite(context: Context, tool: StackTool) {
        val next =
            favorites(context).toMutableList().apply {
                if (!remove(tool)) add(tool)
            }
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit {
            putString(KEY_FAVORITES, next.joinToString(",") { it.name })
        }
    }
}

internal data class StackDesign(val id: String, val name: String, val operations: List<StackOperation>)

internal object StackDesignStore {
    private const val PREFERENCES = "fossin_stack_designs"
    private const val KEY = "designs"
    const val MAX_DESIGNS = 24

    fun canSave(operations: List<StackOperation>) =
        operations.isNotEmpty() &&
            operations.all {
                it.mask == null && it.state.lutUri == null && it.state.overlayUri == null
            }

    /** Caller runs this on Dispatchers.IO. Never silently flatten a mask or drop an asset. */
    @Synchronized
    fun save(context: Context, name: String, operations: List<StackOperation>): List<StackDesign> {
        require(canSave(operations) && name.isNotBlank())
        val records = read(context)
        val current = decode(context, records)
        check(current.size < MAX_DESIGNS)
        val record =
            JsonObject().apply {
                addProperty("id", UUID.randomUUID().toString())
                addProperty("name", name.trim())
                add("operations", encodeDesign(operations))
            }
        // Verify the exact data we are about to persist. A failed save must leave all existing entries intact.
        val design = requireNotNull(decodeRecord(context, record))
        records.add(record)
        persist(context, records)
        return current + design
    }

    @Synchronized
    fun remove(context: Context, id: String): List<StackDesign> {
        val records = read(context)
        val index = records.indexOfFirst { item ->
            item.isJsonObject && decodeRecord(context, item.asJsonObject)?.id == id
        }
        if (index >= 0) {
            records.remove(index)
            persist(context, records)
        }
        return decode(context, records)
    }

    private fun persist(context: Context, records: JsonArray) {
        check(
            context
                .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY, records.toString())
                .commit()
        )
    }

    // Reading the list is best-effort. Mutations must fail closed if the entire document cannot be read.
    fun list(context: Context): List<StackDesign> = runCatching { decode(context, read(context)) }.getOrDefault(emptyList())

    private fun read(context: Context): JsonArray {
        val raw = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getString(KEY, null) ?: return JsonArray()
        return JsonParser.parseString(raw).asJsonArray
    }

    private fun decode(context: Context, records: JsonArray): List<StackDesign> = records.mapNotNull { item ->
        if (item.isJsonObject) decodeRecord(context, item.asJsonObject) else null
    }

    private fun decodeRecord(context: Context, value: JsonObject): StackDesign? = runCatching {
        val operations =
            requireNotNull(value.getAsJsonArray("operations")).map {
                requireNotNull(decodeDesignOperation(it.asJsonObject))
            }
        require(canSave(operations))
        // Legacy records have no ID. Give them a repeatable identity independent of the current list position.
        val id = value.string("id") ?: UUID.nameUUIDFromBytes(value.toString().toByteArray()).toString()
        StackDesign(id, value.string("name") ?: context.getString(R.string.preset_title), operations)
    }
        .getOrNull()

    private fun encodeDesign(operations: List<StackOperation>) =
        JsonArray().apply {
            operations.forEach { operation ->
                val bundle =
                    requireNotNull(
                        with(editorStateSaver) { FossinProjectSaverScope.save(operation.state.copy(lut = null)) }
                    )
                add(
                    JsonObject().apply {
                        addProperty("tool", operation.tool.name)
                        addProperty("type", operation.type.name)
                        addProperty("payloadVersion", operation.payloadVersion)
                        add("state", encodeBundle(bundle))
                        addProperty("enabled", operation.enabled)
                        operation.preset?.let { addProperty("preset", it) }
                    }
                )
            }
        }

    private fun decodeDesignOperation(value: JsonObject): StackOperation? = runCatching {
        val tool = value.string("tool")?.let { enumValueOf<StackTool>(it) } ?: return@runCatching null
        val state = value.get("state")?.let(::decodeBundle)?.let(editorStateSaver::restore) ?: return@runCatching null
        StackOperation(
            tool = tool,
            type = tool.operationType,
            payloadVersion = value.int("payloadVersion").also { require(it == 1) },
            enabled = value.get("enabled")?.asBoolean ?: true,
            state = state,
            preset = value.string("preset"),
        )
    }
        .getOrNull()

    private fun JsonObject.string(key: String) = get(key)?.takeUnless { it.isJsonNull }?.asString

    private fun JsonObject.int(key: String) = runCatching { get(key).asInt }.getOrDefault(1)
}
