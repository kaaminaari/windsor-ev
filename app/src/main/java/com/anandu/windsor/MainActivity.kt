package com.anandu.windsor

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.anandu.windsor.ui.AppViewModel
import com.anandu.windsor.ui.ChargingScreen
import com.anandu.windsor.ui.ControlsScreen
import com.anandu.windsor.ui.Dest
import com.anandu.windsor.ui.HealthScreen
import com.anandu.windsor.ui.HomeScreen
import com.anandu.windsor.ui.LoginScreen
import com.anandu.windsor.ui.Palette
import com.anandu.windsor.ui.SettingsScreen
import com.anandu.windsor.ui.TabBar
import com.anandu.windsor.ui.TripsScreen
import com.anandu.windsor.ui.WindsorTheme
import com.anandu.windsor.ui.CommandMenu
import com.anandu.windsor.ui.CommandPalette
import com.anandu.windsor.ui.DepthHost
import com.anandu.windsor.ui.Toaster

// FragmentActivity (a ComponentActivity) so BiometricPrompt can attach to it.
class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Black background, so light status- and navigation-bar icons.
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        preferHighestRefreshRate()
        setContent { WindsorTheme { Root(vm) } }
        window.decorView.postDelayed({ previewLiveCharge(intent) }, 1500)
    }

    /** Ask for the display's fastest mode (120 Hz on this phone) at the current resolution, so scrolling is smooth. */
    private fun preferHighestRefreshRate() {
        val display = if (android.os.Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        display ?: return
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        previewLiveCharge(intent)
    }

    /** Debug builds only: `am start ... --ez previewLiveCharge true` shows a sample charging Live Update for a minute. */
    private fun previewLiveCharge(intent: android.content.Intent?) {
        val debuggable = applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (!debuggable || intent?.getBooleanExtra("previewLiveCharge", false) != true) return
        val base = vm.latest.value ?: return
        val sample = base.copy(charging = true, pluggedIn = true, chargePowerKw = 7.2, chargeRemainingMin = 144, timeMs = System.currentTimeMillis())
        com.anandu.windsor.work.LiveCharge.post(this, com.anandu.windsor.work.LiveCharge.estimate(sample, System.currentTimeMillis() + 60_000), vm.prefs.value, 12.4, sample.timeMs)
        window.decorView.postDelayed({ com.anandu.windsor.work.LiveCharge.clear(this) }, 60_000)
    }

    override fun onResume() {
        super.onResume()
        // Opening the app is a good moment for fresh data, unless the last reading is recent.
        val last = vm.latest.value?.timeMs ?: 0L
        if (vm.account.value != null && System.currentTimeMillis() - last > 5 * 60_000) vm.refresh()
    }
}

@Composable
private fun Root(vm: AppViewModel) {
    val account by vm.account.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(Dest.HOME.ordinal) }
    // Where Settings was opened from, so Back returns there.
    var cameFrom by rememberSaveable { mutableIntStateOf(Dest.HOME.ordinal) }
    // A tab number saved by an older version of the app may no longer exist.
    val dest = Dest.entries.getOrElse(tab) { Dest.HOME }
    fun open(d: Dest) {
        if (d == Dest.SETTINGS && dest != Dest.SETTINGS) cameFrom = tab
        tab = d.ordinal
    }

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(account != null) {
        if (account != null && Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    // Back leaves Settings for the screen it was opened from, and any other tab for Home, before leaving the app.
    BackHandler(enabled = account != null && dest != Dest.HOME) { tab = if (dest == Dest.SETTINGS) cameFrom else Dest.HOME.ordinal }

    // Pure black behind everything, so when a drawer opens and the app steps back, the edges fall into black.
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
        DepthHost {
            Scaffold(
                containerColor = Palette.background,
                bottomBar = { if (account != null && dest.inBar) TabBar(dest, ::open) },
            ) { padding ->
                Box(Modifier.fillMaxSize().background(Palette.background).padding(padding)) {
                    if (account == null) {
                        LoginScreen(vm)
                    } else {
                        // Tabs change tens of times a day, so the switch is a quick fade and nothing more.
                        AnimatedContent(
                            dest, label = "screen",
                            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(90)) },
                        ) { d ->
                            when (d) {
                                Dest.HOME -> HomeScreen(vm, ::open)
                                Dest.CONTROLS -> ControlsScreen(vm, ::open)
                                Dest.TRIPS -> TripsScreen(vm, ::open)
                                Dest.CHARGING -> ChargingScreen(vm, ::open)
                                Dest.HEALTH -> HealthScreen(vm, ::open)
                                Dest.SETTINGS -> SettingsScreen(vm, onBack = { tab = cameFrom })
                            }
                        }
                    }
                }
            }
        }
        if (account != null && CommandMenu.open) {
            CommandPalette(vm, ::open, onClose = { CommandMenu.open = false })
        }
        Toaster()
    }
}
