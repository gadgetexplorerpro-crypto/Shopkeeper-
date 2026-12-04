package com.example

import android.content.Context
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.example.ui.localization.ProvideAppStrings
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.theme.ShopKeeperTheme
import com.example.ui.viewmodel.ShopKeeperUiState
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun appNameMatchesShopKeeper() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("ShopKeeper", context.getString(R.string.app_name))
    }

    @Test
    fun urduLanguageActivatesRightToLeftLayoutDirection() {
        var observedDirection: LayoutDirection? = null
        composeTestRule.setContent {
            ShopKeeperTheme(themeMode = "LIGHT", languageCode = "ur") {
                ProvideAppStrings(languageCode = "ur") {
                    observedDirection = LocalLayoutDirection.current
                    OnboardingScreen(
                        initialLanguage = "ur",
                        onLanguageChanged = {},
                        onComplete = { _, _, _ -> }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(LayoutDirection.Rtl, observedDirection)
        composeTestRule.onNodeWithText("شاپ کیپر میں خوش آمدید").assertIsDisplayed()
    }

    @Test
    fun emptyDashboardShowsGenuineEmptyStateWithCta() {
        composeTestRule.setContent {
            ShopKeeperTheme(themeMode = "LIGHT", languageCode = "en") {
                ProvideAppStrings(languageCode = "en") {
                    DashboardScreen(
                        state = ShopKeeperUiState(isLoading = false),
                        onSelectPeriod = {},
                        onNavigateToPos = {},
                        onNavigateToInventory = {},
                        onNavigateToPurchases = {},
                        onNavigateToKhata = {},
                        onNavigateToExpenses = {},
                        onNavigateToReports = {},
                        onNavigateToSettings = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("empty_state_cta"))
        composeTestRule.onNodeWithText("Your Ledger Is Ready").assertIsDisplayed()
        composeTestRule.onNodeWithTag("empty_state_cta").assertIsDisplayed()
    }
}
