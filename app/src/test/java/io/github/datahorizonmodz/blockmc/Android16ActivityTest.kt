package io.github.datahorizonmodz.blockmc

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** API 36 framework + actual Compose activity; not a physical-device renderer benchmark. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h852dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Android16ActivityTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun librarySettingsBackAndReadOnlyArchivePicker() {
        ui.onNodeWithText("Pengaturan").performClick()
        ui.onNodeWithText("DIAGNOSTIK LOKAL").assertExists()
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithText("Impor .mcworld").assertIsDisplayed().performClick()
        ui.runOnIdle {
            assertEquals(Intent.ACTION_OPEN_DOCUMENT,
                shadowOf(ui.activity).nextStartedActivityForResult.intent.action)
        }
    }
}
