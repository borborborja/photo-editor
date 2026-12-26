package com.hinnka.mycamera.fossin

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StackPortableStateTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** Full schema 5 Tune layers emitted on Android 11 and 16 use different array encodings. */
    @Test
    fun legacyLayersMigrateBetweenAndroidVersionsWithoutChangingTheRecipe() {
        for ((api, exposure) in listOf(30 to 0.27f, 36 to 0.48290586f)) {
            val bytes = instrumentation.context.assets.open("legacy-tune-api$api.bin").use { it.readBytes() }
            val legacy = JsonPrimitive(Base64.encodeToString(bytes, Base64.NO_WRAP))
            val state = requireNotNull(decodeBundle(legacy)?.let(editorStateSaver::restore))
            assertEquals(EditorState(exposure = exposure), state)
            val payload = requireNotNull(with(editorStateSaver) { FossinProjectSaverScope.save(state) })
            val json = encodeBundle(payload)
            assertEquals(exposure, json.get("exposure").asFloat, 0f)
            assertEquals(state, decodeBundle(JsonParser.parseString(json.toString()))?.let(editorStateSaver::restore))
        }
    }
}
