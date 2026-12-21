package io.github.datahorizonmodz.blockmc

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class LibraryNavigationTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    @Test fun opensLocalDiagnosticsAndReturnsToImportActions(){
        compose.onNodeWithText("Impor .mcworld").assertHasClickAction()
        compose.onNodeWithText("Pengaturan").performClick()
        compose.onNodeWithText("DIAGNOSTIK LOKAL").assertExists()
        compose.onNodeWithContentDescription("Kurangi gerak").assertExists()
        compose.onNodeWithText("Kembali").performClick()
        compose.onNodeWithText("Impor .mcworld").assertIsDisplayed()
        compose.onNodeWithText("Folder").assertHasClickAction()
    }
}
