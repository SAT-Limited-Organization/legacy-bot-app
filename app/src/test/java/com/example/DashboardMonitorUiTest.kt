package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.data.BotDeployment
import com.example.data.ConnectionStatus
import com.example.data.HostingPlatform
import com.example.data.RepoTelemetry
import com.example.ui.screens.DashboardScreen
import com.example.ui.theme.LegacyMdTheme
import com.example.ui.viewmodels.UiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DashboardMonitorUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `dashboard displays fleet deployment status and filters endpoints`() {
        var pingAllInvoked = false
        val sampleNodes = listOf(
            BotDeployment(
                id = "node-1",
                name = "Alpha Node",
                platform = HostingPlatform.RENDER.name,
                endpointUrl = "https://alpha-bot.onrender.com",
                connectionStatus = ConnectionStatus.CONNECTED.name,
                lastLatencyMs = 140L,
                lastPingMessage = "HTTP 200 (140ms)"
            ),
            BotDeployment(
                id = "node-2",
                name = "Beta Pair Node",
                platform = HostingPlatform.KOYEB.name,
                endpointUrl = "https://beta-bot.koyeb.app",
                connectionStatus = ConnectionStatus.PAIRING.name,
                lastLatencyMs = 260L,
                lastPingMessage = "Pairing ready"
            )
        )

        composeTestRule.setContent {
            LegacyMdTheme {
                DashboardScreen(
                    deploymentsState = UiState.Success(sampleNodes),
                    repoTelemetry = RepoTelemetry(),
                    probeInProgress = false,
                    probingDeploymentIds = emptySet(),
                    onRefreshRepo = {},
                    onCreateNew = {},
                    onEditDeployment = {},
                    onOpenConnector = {},
                    onQuickProbe = {},
                    onPingAllEndpoints = { pingAllInvoked = true },
                    onQuickUpdateEndpoint = { _, _, _, _ -> },
                    onDeleteDeployment = {},
                    onNotify = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dashboard_lazy_column")
            .performScrollToNode(hasTestTag("fleet_ping_all_button"))
        composeTestRule.onNodeWithText("Deployment Status").assertIsDisplayed()
        composeTestRule.onNodeWithText("1/2 online • 200ms avg").assertIsDisplayed()

        composeTestRule.onNodeWithTag("fleet_ping_all_button").performClick()
        assertTrue(pingAllInvoked)

        composeTestRule.onNodeWithTag("dashboard_lazy_column")
            .performScrollToNode(hasTestTag("deployment_card_node-1"))
        composeTestRule.onNodeWithTag("deployment_card_node-1").assertIsDisplayed()

        composeTestRule.onNodeWithTag("dashboard_lazy_column")
            .performScrollToNode(hasTestTag("deployment_card_node-2"))
        composeTestRule.onNodeWithTag("deployment_card_node-2").assertIsDisplayed()

        composeTestRule.onNodeWithTag("dashboard_lazy_column")
            .performScrollToNode(hasTestTag("endpoint_filter_pairing"))
        composeTestRule.onNodeWithTag("endpoint_filter_pairing").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("deployment_card_node-1").assertDoesNotExist()
        composeTestRule.onNodeWithTag("dashboard_lazy_column")
            .performScrollToNode(hasTestTag("deployment_card_node-2"))
        composeTestRule.onNodeWithTag("deployment_card_node-2").assertIsDisplayed()

        composeTestRule.onNodeWithTag("quick_edit_endpoint_node-2").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("quick_endpoint_url_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("save_and_ping_endpoint_button").assertIsDisplayed()
    }
}
