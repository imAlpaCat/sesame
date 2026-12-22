package io.github.imalpacat.tidepass

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.core.os.LocaleListCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.gms.auth.api.phone.SmsRetriever
import io.github.imalpacat.tidepass.data.CodeAccess
import io.github.imalpacat.tidepass.sms.VerificationCodes
import io.github.imalpacat.tidepass.ui.ApprovalDialog
import io.github.imalpacat.tidepass.ui.BackgroundActions
import io.github.imalpacat.tidepass.ui.BackgroundScreen
import io.github.imalpacat.tidepass.ui.DeviceStatus
import io.github.imalpacat.tidepass.ui.DiagnosticsScreen
import io.github.imalpacat.tidepass.ui.HistoryScreen
import io.github.imalpacat.tidepass.ui.HomeActions
import io.github.imalpacat.tidepass.ui.HomeScreen
import io.github.imalpacat.tidepass.ui.Language
import io.github.imalpacat.tidepass.ui.MainViewModel
import io.github.imalpacat.tidepass.ui.OnboardingActions
import io.github.imalpacat.tidepass.ui.OnboardingScreen
import io.github.imalpacat.tidepass.ui.PrivacyScreen
import io.github.imalpacat.tidepass.ui.Screen
import io.github.imalpacat.tidepass.ui.SettingsActions
import io.github.imalpacat.tidepass.ui.SettingsScreen
import io.github.imalpacat.tidepass.ui.TidepassTheme
import io.github.imalpacat.tidepass.ui.UiState
import io.github.imalpacat.tidepass.ui.isDark
import kotlinx.coroutines.launch

/** Hosts the screens and does the few things only an activity can: permissions, system pages, consent sheets. */
class MainActivity : AppCompatActivity() {
    private val container get() = (application as TidepassApp).container
    private val model: MainViewModel by viewModels { viewModelFactory { initializer { MainViewModel(container) } } }
    private var device by mutableStateOf(DeviceStatus())

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { model.state.value == null }
        super.onCreate(savedInstanceState)
        // The recent-apps thumbnail could show a phone number or a code being typed.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        presetChinese()
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            state?.let { shown ->
                val dark = isDark(shown.theme)
                LaunchedEffect(dark) {
                    val bars = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                    enableEdgeToEdge(bars, bars)
                }
                TidepassTheme(shown.theme) { Content(shown) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        container.inForeground = true
        model.onVisible()
    }

    override fun onResume() {
        super.onResume()
        refreshDevice()
    }

    override fun onStop() {
        container.inForeground = false
        super.onStop()
    }

    @Composable
    private fun Content(state: UiState) {
        val consentResult = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
            val message = result.data?.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE)
            if (result.resultCode == Activity.RESULT_OK && message != null) model.consentGranted(message)
        }
        val sheet by model.consentSheet.collectAsStateWithLifecycle()
        LaunchedEffect(sheet) {
            sheet?.let {
                model.consentShown()
                consentResult.launch(it)
            }
        }
        val smsPermission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
            model.setCodeAccess(if (granted) CodeAccess.HandsFree else CodeAccess.AskEachTime)
            refreshDevice()
        }

        if (!state.onboarded) {
            OnboardingScreen(
                OnboardingActions(model::savePhone, model::setCodeAccess, {
                    model.finishOnboarding()
                    refreshDevice()
                })
            )
            return
        }

        var screen by rememberSaveable { mutableStateOf(Screen.Home) }
        val back = { screen = if (screen == Screen.Settings) Screen.Home else Screen.Settings }
        BackHandler(screen != Screen.Home) { back() }
        when (screen) {
            Screen.Home -> HomeScreen(
                state,
                HomeActions(
                    signIn = model::signIn,
                    stop = model::stop,
                    setUp = { screen = Screen.Settings },
                    openWifi = { open(Intent(Settings.Panel.ACTION_WIFI)) },
                    reconfirm = model::reconfirmPortal,
                    enterCode = model::enterCode,
                    setAutomatic = model::setAutomatic,
                    openSettings = { screen = Screen.Settings }
                )
            )

            Screen.Settings -> SettingsScreen(
                state,
                device,
                SettingsActions(
                    back = back, open = { screen = it }, savePhone = model::savePhone, setNetworkName = model::setNetworkName,
                    forgetPortal = model::forgetPortal,
                    setCodeAccess = {
                        if (it ==
                            CodeAccess.HandsFree
                        ) {
                            smsPermission.launch(Manifest.permission.RECEIVE_SMS)
                        } else {
                            model.setCodeAccess(it)
                        }
                    },
                    openNotificationSettings = {
                        open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                    },
                    setNotifySuccess = model::setNotifySuccess, setLanguage = ::setLanguage, setTheme = model::setTheme,
                    openSource = { open(Intent(Intent.ACTION_VIEW, BuildConfig.SOURCE_URL.toUri())) },
                    erase = {
                        model.erase()
                        screen = Screen.Home
                    }
                )
            )

            Screen.Background -> BackgroundScreen(
                device,
                state.codeAccess == CodeAccess.HandsFree,
                BackgroundActions(autostartPage()?.let { page -> { open(page) } }, { open(batteryPage()) }, { open(miuiPermissionPage()) }),
                back
            )

            Screen.History -> HistoryScreen(state, back)

            Screen.Diagnostics -> {
                val lines by model.diagnostics.collectAsStateWithLifecycle()
                DiagnosticsScreen(state, lines, back)
            }

            Screen.Privacy -> PrivacyScreen(back)
        }
        state.approval?.let { ApprovalDialog(it, { model.approve(it.trust) }, model::decline) }
    }

    /** Chinese is the product's first language whatever the system is set to. Applied once, then never again. */
    private fun presetChinese() {
        lifecycleScope.launch {
            if (container.store.current().languagePreset) return@launch
            container.store.edit { it.copy(languagePreset = true) }
            if (AppCompatDelegate.getApplicationLocales().isEmpty) setLanguage(Language.Chinese)
        }
    }

    private fun setLanguage(language: Language) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
        refreshDevice()
        container.notifier.createChannels()
    }

    private fun refreshDevice() {
        val tag = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        device = DeviceStatus(
            notificationsAllowed = NotificationManagerCompat.from(this).areNotificationsEnabled(),
            backgroundUnrestricted = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
            smsAllowed = VerificationCodes.canReceiveSms(this),
            language = when {
                tag.isEmpty() -> Language.System
                tag.startsWith("zh") -> Language.Chinese
                else -> Language.English
            }
        )
    }

    private fun appDetails() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))

    private fun batteryPage(): Intent = Intent().setComponent(
        ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
    ).putExtra("package_name", packageName).putExtra("package_label", getString(R.string.app_name)).orElse(appDetails())

    private fun autostartPage(): Intent? = Intent().setComponent(
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
    ).takeIf { it.resolveActivity(packageManager) != null }

    private fun miuiPermissionPage(): Intent =
        Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", packageName).orElse(appDetails())

    private fun Intent.orElse(fallback: Intent): Intent = if (resolveActivity(packageManager) != null) this else fallback

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            startActivity(appDetails())
        } catch (_: SecurityException) {
            // Some vendor pages exist but are not exported.
            startActivity(appDetails())
        }
    }
}
