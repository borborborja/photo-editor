package com.hinnka.mycamera.fossin

import android.app.Application
import android.content.Context
import com.google.gson.JsonNull
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class StackDesignStoreTest {
    private val context
        get() = RuntimeEnvironment.getApplication()

    private val preferences
        get() = context.getSharedPreferences("fossin_stack_designs", Context.MODE_PRIVATE)

    private val operation = StackOperation(tool = StackTool.Tune, state = EditorState(exposure = .35f), enabled = false)

    @Test
    fun unreadableEntriesStayIntactAndRemovalTargetsOnlyTheConfirmedDesign() {
        StackDesignStore.save(context, "Original", listOf(operation))
        val data = JsonParser.parseString(preferences.getString("designs", null)).asJsonArray
        val legacy = data[0].asJsonObject.apply { remove("id") }
        val newer =
            legacy.deepCopy().apply {
                addProperty("name", "Future")
                getAsJsonArray("operations")[0].asJsonObject.addProperty("payloadVersion", 100)
            }
        data.add(JsonNull.INSTANCE)
        data.add(newer)
        preferences.edit().putString("designs", data.toString()).commit()
        val first = StackDesignStore.list(context).single()
        assertEquals("Original", first.name)
        assertFalse(first.operations.single().enabled)
        val second = StackDesignStore.save(context, "Second", listOf(operation)).last()
        assertEquals(listOf("Second"), StackDesignStore.remove(context, first.id).map { it.name })
        assertEquals(second.id, StackDesignStore.remove(context, first.id).single().id)
        assertTrue(StackDesignStore.remove(context, second.id).isEmpty())
        val preserved = JsonParser.parseString(preferences.getString("designs", null)).asJsonArray
        assertTrue(preserved[0].isJsonNull)
        assertEquals(newer, preserved[1])
    }

    @Test
    fun savingCannotEraseUnreadableStorageOrDiscardALayerDependency() {
        preferences.edit().putString("designs", "[bad").commit()
        assertTrue(runCatching { StackDesignStore.save(context, "New", listOf(operation)) }.isFailure)
        assertEquals("[bad", preferences.getString("designs", null))
        assertFalse(StackDesignStore.canSave(listOf(operation.copy(mask = StackMask(byteArrayOf(1), 1, 1)))))
        assertFalse(
            StackDesignStore.canSave(listOf(operation.copy(state = EditorState(overlayUri = "file:///overlay.jpg"))))
        )
        assertFalse(StackDesignStore.canSave(listOf(operation.copy(state = EditorState(lutUri = "file:///film.cube")))))
    }

    @Test
    fun addingADesignAtCapacityDoesNotSilentlyDeleteTheOldest() {
        repeat(StackDesignStore.MAX_DESIGNS) { StackDesignStore.save(context, it.toString(), listOf(operation)) }
        assertTrue(runCatching { StackDesignStore.save(context, "New", listOf(operation)) }.isFailure)
        val stored = StackDesignStore.list(context)
        assertEquals("0", stored.first().name)
        StackDesignStore.remove(context, stored.last().id)
        assertEquals("New", StackDesignStore.save(context, "New", listOf(operation)).last().name)
    }
}
