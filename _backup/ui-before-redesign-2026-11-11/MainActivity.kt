package com.anandu.windsor

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import com.anandu.windsor.ui.ControlsScreen
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.anandu.windsor.ui.AppViewModel
import com.anandu.windsor.ui.ChargingScreen
import com.anandu.windsor.ui.HealthScreen
import com.anandu.windsor.ui.HomeScreen
import com.anandu.windsor.ui.LoginScreen
import com.anandu.windsor.ui.Palette
import com.anandu.windsor.ui.pressScale
import com.anandu.windsor.ui.SettingsScreen
import com.anandu.windsor.ui.TripsScreen
import com.anandu.windsor.ui.WindsorTheme

// FragmentActivity (a ComponentActivity) so BiometricPrompt can attach to it.
class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light background, so dark status- and navigation-bar icons.
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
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

private enum class Tab(val label: String, val icon: ImageVector, val inBar: Boolean = true) {
    HOME("Car", Icons.Filled.DirectionsCar),
    CONTROLS("Controls", Icons.Filled.Tune),
    PLAN("Plan", Icons.Filled.Map),
    TRIPS("Trips", Icons.Filled.Route),
    CHARGING("Charging", Icons.Filled.BatteryChargingFull),
    HEALTH("Health", Icons.Filled.Favorite),
    // Opened from the profile button; kept out of the bar so the bar stays short.
    SETTINGS("Settings", Icons.Filled.Settings, inBar = false),
}

@Composable
private fun Root(vm: AppViewModel) {
    val account by vm.account.collectAsState()
    val message by vm.message.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(account != null) {
        if (account != null && Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    // Back from Settings returns to the Car tab instead of leaving the app.
    androidx.activity.compose.BackHandler(enabled = tab == Tab.SETTINGS.ordinal) { tab = Tab.HOME.ordinal }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    Scaffold(
        containerColor = Palette.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (account != null) {
                FloatingTabBar(tab) { tab = it }
            }
        },
    ) { padding ->
        // Showroom floor: bright at the top, settling into soft grey.
        Box(Modifier.fillMaxSize().background(Palette.background))
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (account == null) {
                LoginScreen(vm)
            } else {
                when (Tab.entries[tab]) {
                    Tab.HOME -> HomeScreen(vm, onOpenSettings = { tab = Tab.SETTINGS.ordinal })
                    Tab.CONTROLS -> ControlsScreen(vm, onOpenSettings = { tab = Tab.SETTINGS.ordinal })
                    Tab.PLAN -> com.anandu.windsor.ui.PlanScreen(onOpenSettings = { tab = Tab.SETTINGS.ordinal })
                    Tab.TRIPS -> TripsScreen(vm)
                    Tab.CHARGING -> ChargingScreen(vm)
                    Tab.HEALTH -> HealthScreen(vm)
                    Tab.SETTINGS -> SettingsScreen(vm)
                }
            }
        }
    }
}

/** Floating pill of round icon buttons; the selected tab is a filled accent circle. */
@Composable
private fun FloatingTabBar(selected: Int, onSelect: (Int) -> Unit) {
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxWidth().androidx_navPadding(),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Row(
            Modifier
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                .background(Palette.surface.copy(alpha = 0.94f))
                .border(1.dp, Palette.hairline, androidx.compose.foundation.shape.RoundedCornerShape(50))
                .padding(6.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        ) {
            Tab.entries.forEachIndexed { i, t ->
                if (!t.inBar) return@forEachIndexed
                val on = selected == i
                val fill by androidx.compose.animation.animateColorAsState(if (on) Palette.cyan else Color(0x0FFFFFFF), androidx.compose.animation.core.tween(220), label = "tabFill")
                val iconTint by androidx.compose.animation.animateColorAsState(if (on) Palette.ink else Palette.muted, androidx.compose.animation.core.tween(220), label = "tabIcon")
                val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                androidx.compose.foundation.layout.Box(
                    Modifier.size(50.dp).pressScale(interaction).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(fill)
                        .clickable(interaction, androidx.compose.material3.ripple(), onClickLabel = t.label, role = androidx.compose.ui.semantics.Role.Tab) { onSelect(i) },
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    Icon(t.icon, t.label, tint = iconTint, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

private fun Modifier.androidx_navPadding(): Modifier = this.navigationBarsPadding().padding(top = 6.dp, bottom = 10.dp)
