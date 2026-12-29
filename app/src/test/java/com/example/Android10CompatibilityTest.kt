package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class Android10CompatibilityTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `mainActivity launches cleanly on Android 10 API 29 without windowIsTranslucent or SplashScreen crash`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.mainClock.advanceTimeBy(120L)
        composeRule.onNodeWithTag("startup_splash_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("Hitrosa").assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(700L)
        composeRule.onNodeWithTag("startup_splash_overlay").assertDoesNotExist()
        composeRule.onNodeWithTag("home_header_title").assertIsDisplayed()
        composeRule.onNodeWithTag("home_app_logo").assertIsDisplayed()
    }
}
