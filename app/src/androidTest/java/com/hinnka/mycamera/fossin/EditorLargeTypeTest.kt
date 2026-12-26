package com.hinnka.mycamera.fossin

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hinnka.mycamera.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorLargeTypeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun compactSpanishLayoutKeepsExportAndNavigationReadableAtDoubleFontSize() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val spanish = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("es-ES")) }
        val resources = context.createConfigurationContext(spanish).resources
        val scale = mutableFloatStateOf(1f)
        var selected: StackEditorTab? = null
        var shared = false
        compose.setContent {
            CompositionLocalProvider(
                LocalResources provides resources,
                LocalDensity provides Density(LocalDensity.current.density, scale.floatValue),
            ) {
                MaterialTheme {
                    Column(Modifier.width(320.dp)) {
                        StackMainNavigation(StackEditorTab.Export) { selected = it }
                        StackExportPanel(
                            rawSource = false,
                            maxEdge = 4096,
                            preferences = PhotoEditorPreferences(),
                            onSize = {},
                            onQuality = {},
                            onMetadata = {},
                            onExport = {},
                            onExportAndDelete = {},
                            onExportPng = {},
                            onShare = { shared = true },
                            onEditablePackage = {},
                        )
                    }
                }
            }
        }

        fun label(id: Int) = compose.onNodeWithText(resources.getString(id))
        fun assertOneLine(id: Int) {
            val text = mutableListOf<TextLayoutResult>()
            compose
                .onNodeWithText(resources.getString(id), useUnmergedTree = true)
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(text) }
            val result = text.single()
            assertEquals(1, result.lineCount)
            assertFalse(result.isLineEllipsized(0))
            assertFalse("${resources.getString(id)} overflows ${result.size}", result.hasVisualOverflow)
        }
        val save = R.string.editor_save_jpeg
        val share = R.string.share
        assertEquals(label(save).getUnclippedBoundsInRoot().top, label(share).getUnclippedBoundsInRoot().top)
        compose.runOnIdle { scale.floatValue = 2f }
        assertTrue(label(save).getUnclippedBoundsInRoot().bottom < label(share).getUnclippedBoundsInRoot().top)
        listOf(save, share, R.string.edit, R.string.fossin_styles, R.string.export).forEach { assertOneLine(it) }
        label(share).performClick()
        label(R.string.edit).performClick()
        compose.runOnIdle {
            assertTrue(shared)
            assertEquals(StackEditorTab.Tools, selected)
        }
    }
}
