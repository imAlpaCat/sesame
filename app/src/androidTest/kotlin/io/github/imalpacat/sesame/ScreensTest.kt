package io.github.imalpacat.sesame

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DarkMode
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.then
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.imalpacat.sesame.core.state.AuthPhase
import io.github.imalpacat.sesame.core.state.Problem
import io.github.imalpacat.sesame.data.CodeAccess
import io.github.imalpacat.sesame.data.ThemeChoice
import io.github.imalpacat.sesame.ui.Approval
import io.github.imalpacat.sesame.ui.ApprovalDialog
import io.github.imalpacat.sesame.ui.BackgroundActions
import io.github.imalpacat.sesame.ui.BackgroundScreen
import io.github.imalpacat.sesame.ui.DeviceStatus
import io.github.imalpacat.sesame.ui.DiagnosticsScreen
import io.github.imalpacat.sesame.ui.HistoryScreen
import io.github.imalpacat.sesame.ui.HomeActions
import io.github.imalpacat.sesame.ui.HomeScreen
import io.github.imalpacat.sesame.ui.OnboardingActions
import io.github.imalpacat.sesame.ui.OnboardingScreen
import io.github.imalpacat.sesame.ui.PrivacyScreen
import io.github.imalpacat.sesame.ui.SesameTheme
import io.github.imalpacat.sesame.ui.SettingsActions
import io.github.imalpacat.sesame.ui.SettingsScreen
import io.github.imalpacat.sesame.ui.daylight
import io.github.imalpacat.sesame.ui.room.Aim
import io.github.imalpacat.sesame.ui.room.DoorwayRenderer
import io.github.imalpacat.sesame.ui.room.FlatPicture
import io.github.imalpacat.sesame.ui.room.Gaze
import io.github.imalpacat.sesame.ui.room.LocalRoom
import io.github.imalpacat.sesame.ui.room.Progress
import io.github.imalpacat.sesame.ui.room.Room
import io.github.imalpacat.sesame.ui.room.RoomState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Every screen in the shapes people actually use, checked for clipped text and small touch targets. */
@RunWith(Parameterized::class)
class ScreensTest(private val setup: Setup) {
    enum class Setup(val size: DpSize, val font: Float, val language: String, val dark: Boolean, val hour: Int) {
        ChineseLight(DpSize(411.dp, 891.dp), 1f, "zh-CN", false, 9),
        ChineseDark(DpSize(411.dp, 891.dp), 1f, "zh-CN", true, 21),
        EnglishLight(DpSize(411.dp, 891.dp), 1f, "en", false, 12),
        SmallLargeType(DpSize(320.dp, 568.dp), 1.5f, "zh-CN", false, 9),
        EnglishSmallLargeType(DpSize(320.dp, 568.dp), 1.5f, "en", true, 18),
        Landscape(DpSize(740.dp, 360.dp), 1f, "zh-CN", true, 18),
        Tablet(DpSize(840.dp, 1100.dp), 1f, "zh-CN", false, 9)
    }

    @get:Rule val compose = createComposeRule()

    private fun show(name: String, gaze: Gaze = Gaze.Door, content: @Composable () -> Unit) {
        compose.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(setup.size) then DeviceConfigurationOverride.FontScale(setup.font) then
                    DeviceConfigurationOverride.Locales(LocaleList(setup.language)) then DeviceConfigurationOverride.DarkMode(setup.dark)
            ) { SesameTheme(ThemeChoice.System, setup.hour) { Room(gaze, still = true) { content() } } }
        }
        compose.waitForIdle()
        // Checking words and targets needs a picture; only the published screenshots need the finished one.
        val enough = if ("$name-${setup.name}" in published) Progress.Finished else Progress.Visible
        compose.waitUntil(20_000) { DoorwayRenderer.progress >= enough }
        compose.waitForIdle()
        capture(name)
        checkText()
        checkTargets()
    }

    private fun capture(name: String) {
        val directory = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(directory, "$name-${setup.name}.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun checkText() {
        val nodes = compose.onAllNodes(
            SemanticsMatcher("has text layout") {
                SemanticsActions.GetTextLayoutResult in it.config
            },
            true
        ).fetchSemanticsNodes()
        for (node in nodes) {
            val layouts = mutableListOf<TextLayoutResult>()
            val read = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            assertTrue(read == true)
            layouts.forEach { assertFalse("Clipped: ${it.layoutInput.text}", it.isClipped()) }
        }
    }

    /**
     * Measures the ink, not its position: centred text is laid out in the full width and then moved.
     * hasVisualOverflow also fires when text simply did not need its full width.
     */
    private fun TextLayoutResult.isClipped() = multiParagraph.didExceedMaxLines ||
        multiParagraph.height > size.height + 1 ||
        (0 until lineCount).any { isLineEllipsized(it) || getLineRight(it) - getLineLeft(it) > size.width + 1 }

    private fun checkTargets() {
        for (node in compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
            val height = with(node.layoutInfo.density) { node.touchBoundsInRoot.height.toDp() }
            // Partly scrolled-off rows report a clipped height; those are reachable by scrolling.
            if (node.boundsInRoot.height >= node.size.height) assertTrue("Target ${node.config} is $height high", height >= 47.dp)
        }
    }

    /** The check has to be able to fail. */
    @Test fun clippedTextIsDetected() {
        val narrow = runCatching { show("self-check") { Box { Text("Demo-Guest Demo-Guest", Modifier.width(40.dp), maxLines = 1) } } }
        assertTrue("Got ${narrow.exceptionOrNull()}", narrow.exceptionOrNull()?.message.orEmpty().startsWith("Clipped"))
    }

    @Test fun homeWaiting() = show("home-waiting") { HomeScreen(Samples.state(AuthPhase.WaitingForNetwork), HomeActions()) }

    @Test fun homeOnline() = show("home-online") { HomeScreen(Samples.state(AuthPhase.SessionValid, signedInHoursAgo = 6), HomeActions()) }

    @Test fun homeSignedInElsewhere() = show("home-elsewhere") { HomeScreen(Samples.state(AuthPhase.SessionValid), HomeActions()) }

    @Test fun homeAwaitingCode() = show("home-code") { HomeScreen(Samples.state(AuthPhase.AwaitingCode), HomeActions()) }

    @Test fun homeFailed() = show("home-failed") { HomeScreen(Samples.state(AuthPhase.ActionRequired, Problem.StillOffline), HomeActions()) }

    @Test fun homeCooldown() = show("home-cooldown") { HomeScreen(Samples.state(AuthPhase.CoolingDown, Problem.RateLimited), HomeActions()) }

    @Test fun homeWifiOff() = show("home-off") { HomeScreen(Samples.state(AuthPhase.WifiOff), HomeActions()) }

    @Test fun pictureWithoutGraphicsDriver() = show("flat") {
        Box(Modifier.fillMaxSize().background(MaterialTheme.daylight.wall)) { FlatPicture(Aim(open = 0.6f)) }
    }

    @Test fun homeSignIn() = show("home-signin") { HomeScreen(Samples.state(AuthPhase.SignInRequired), HomeActions()) }

    @Test fun homeSubmitting() = show("home-submitting") { HomeScreen(Samples.state(AuthPhase.Submitting), HomeActions()) }

    @Test fun homeNoCode() = show("home-nocode") { HomeScreen(Samples.state(AuthPhase.ActionRequired, Problem.CodeTimeout), HomeActions()) }

    @Test fun onboarding() = show("onboarding") { OnboardingScreen(OnboardingActions()) }

    @Test fun settings() = show("settings", Gaze.Wall) {
        SettingsScreen(Samples.state(AuthPhase.SessionValid), DeviceStatus(backgroundUnrestricted = false, smsAllowed = true), SettingsActions())
    }

    @Test fun background() = show("background", Gaze.Wall) {
        BackgroundScreen(DeviceStatus(backgroundUnrestricted = false), true, BackgroundActions({}, {}, {})) {}
    }

    @Test fun history() = show("history", Gaze.Floor) { HistoryScreen(Samples.state(AuthPhase.SessionValid)) {} }

    @Test fun diagnostics() = show("diagnostics", Gaze.Wall) { DiagnosticsScreen(Samples.state(AuthPhase.SignInRequired), emptyList()) {} }

    @Test fun privacy() = show("privacy", Gaze.Wall) { PrivacyScreen {} }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun setups() = Setup.entries

        /** Pictures used in the README. */
        private val published = setOf(
            "home-online-ChineseLight",
            "settings-ChineseLight",
            "home-online-ChineseDark",
            "home-code-ChineseDark",
            "home-online-EnglishLight",
            "home-code-EnglishLight",
            "settings-EnglishLight"
        )
    }
}

class BehaviourTest {
    @get:Rule val compose = createComposeRule()

    @Composable
    private fun Scene(content: @Composable () -> Unit) = SesameTheme { Room(Gaze.Door, still = true) { content() } }

    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test fun onboardingRejectsBadNumbersAndContinuesWithGoodOnes() {
        val saved = mutableListOf<String>()
        compose.setContent {
            Scene {
                OnboardingScreen(
                    OnboardingActions(savePhone = {
                        saved += it
                        true
                    })
                )
            }
        }
        compose.onNodeWithText(text(R.string.action_setup)).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("123")
        compose.onNodeWithText(text(R.string.action_continue)).performClick()
        compose.onNodeWithText(text(R.string.phone_invalid)).assertIsDisplayed()
        assertTrue(saved.isEmpty())
        compose.onNodeWithText("123").performTextReplacement("138 0000 0000")
        compose.onNodeWithText(text(R.string.action_continue)).performClick()
        assertEquals(listOf("138 0000 0000"), saved)
        compose.onNodeWithText(text(R.string.onboarding_access_title)).assertIsDisplayed()
    }

    @Test fun codeCanBeTypedAndIsSubmittedOnce() {
        val codes = mutableListOf<String>()
        compose.setContent {
            Scene {
                HomeScreen(
                    Samples.state(AuthPhase.AwaitingCode),
                    HomeActions(enterCode = {
                        codes += it
                        true
                    })
                )
            }
        }
        compose.onNode(hasSetTextAction()).performTextInput("000123")
        compose.onNodeWithText(text(R.string.code_submit)).performClick()
        assertEquals(listOf("000123"), codes)
    }

    @Test fun workingStateOffersOnlyStop() {
        var stopped = 0
        compose.setContent { Scene { HomeScreen(Samples.state(AuthPhase.Submitting), HomeActions(stop = { stopped++ })) } }
        compose.onNodeWithText(text(R.string.action_signin)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.action_stop)).performClick()
        assertEquals(1, stopped)
    }

    @Test fun approvalNamesTheOperatorBeforeAnythingIsSent() {
        var accepted = false
        val approval = Approval("*.guest.example", "Test CA", "ab".repeat(32), Samples.state(AuthPhase.AwaitingPortalApproval).trust!!)
        compose.setContent { Scene { ApprovalDialog(approval, { accepted = true }, {}) } }
        compose.onNodeWithText("guest.example").assertIsDisplayed()
        assertFalse(accepted)
        compose.onNodeWithText(text(R.string.approval_accept)).performClick()
        assertTrue(accepted)
    }

    @Test fun revokedSmsPermissionIsShownHonestly() {
        val state = Samples.state(AuthPhase.SessionValid).copy(codeAccess = CodeAccess.HandsFree)
        compose.setContent { Scene { SettingsScreen(state, DeviceStatus(smsAllowed = false), SettingsActions()) } }
        compose.onNodeWithText(text(R.string.access_ask)).assertExists()
    }

    @Test fun aNewSignInIsNotExplainedWithYesterdaysRecord() {
        val state = Samples.state(AuthPhase.Authenticated, signedInHoursAgo = 0)
        val behind = state.copy(history = state.history.drop(1))
        compose.setContent { Scene { HomeScreen(behind, HomeActions()) } }
        compose.onNodeWithText(text(R.string.state_signed_in_detail)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.action_recheck)).assertIsDisplayed()
    }

    @Test fun vpnIsNamedInTheTitle() {
        compose.setContent { Scene { HomeScreen(Samples.state(AuthPhase.PortalUnavailable, Problem.BlockedByVpn), HomeActions()) } }
        compose.onNodeWithText(text(R.string.title_vpn)).assertIsDisplayed()
    }

    @Test fun automaticSignInCanBeTurnedBackOnWhereItIsMissed() {
        var automatic: Boolean? = null
        val state = Samples.state(AuthPhase.SignInRequired).copy(automatic = false)
        compose.setContent { Scene { HomeScreen(state, HomeActions(setAutomatic = { automatic = it })) } }
        compose.onNodeWithText(text(R.string.auto_off)).performClick()
        assertEquals(true, automatic)
    }

    @Test fun aQuickCheckLeavesTheDoorAlone() {
        val room = RoomState()
        var phase by mutableStateOf(AuthPhase.SessionValid)
        compose.setContent {
            Scene { CompositionLocalProvider(LocalRoom provides room) { HomeScreen(Samples.state(phase), HomeActions()) } }
        }
        compose.waitForIdle()
        val open = room.door
        assertEquals(1f, open.open)
        compose.mainClock.autoAdvance = false
        phase = AuthPhase.CheckingNetwork
        compose.mainClock.advanceTimeBy(500)
        assertEquals(open, room.door)
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue("A long check does show", room.door.open < 1f)
    }
}
