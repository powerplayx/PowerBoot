package com.powerboot.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.powerboot.app.ui.MainViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Launches the real exported Activity (theme, edge-to-edge setup, default ViewModel factory) and
 * checks that the Compose root appears and bottom navigation works.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class MainActivityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesIntoCreateAndNavigatesToAbout() {
        val viewModel = ViewModelProvider(composeRule.activity)[MainViewModel::class.java]
        composeRule.waitUntil(timeoutMillis = 10_000) { !viewModel.state.value.isRefreshingDrives }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Make a drive", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("tab_about").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("About PowerBoot").assertIsDisplayed()
    }
}

