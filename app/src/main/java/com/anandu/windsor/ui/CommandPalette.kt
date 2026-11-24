package com.anandu.windsor.ui

import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.EvStation
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.security.Biometric
import com.anandu.windsor.work.Command

/** One thing the palette can do. [words] are extra search terms people might type. */
private class Item(val group: String, val icon: ImageVector, val title: String, val hint: String, val words: String = "", val run: () -> Unit)

/** Open state of the palette, so any screen's search button can open it. */
object CommandMenu {
    var open by mutableStateOf(false)
}

/**
 * The command palette, after cmdk: type a few letters and every action in the app is one tap
 * away, from "lock" and "cool" to "charge limit". It opens instantly with the keyboard up, filters
 * as you type, and the return key runs the top result. Car commands still ask for a fingerprint.
 */
@Composable
fun CommandPalette(vm: AppViewModel, onOpen: (Dest) -> Unit, onClose: () -> Unit) {
    val latest by vm.latest.collectAsState()
    val prefs by vm.prefs.collectAsState()
    val account by vm.account.collectAsState()
    val activity = LocalContext.current as androidx.fragment.app.FragmentActivity
    val hasPin = account?.pinHash != null
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }

    fun car(cmd: Command) {
        onClose()
        if (!hasPin) { vm.say("Add your MG app PIN in Settings to send commands."); onOpen(Dest.SETTINGS); return }
        Biometric.authenticate(activity, "Confirm it's you", cmd.label, onFail = { if (it != "Cancelled") vm.say(it) }) { vm.run(cmd) }
    }
    fun go(d: Dest, tripsMode: Int? = null) { onClose(); tripsMode?.let { NavState.tripsMode = it }; onOpen(d) }

    val locked = latest?.locked == true
    val cooling = latest?.climateOn == true
    val items = listOf(
        if (locked) Item("Car", Icons.Outlined.LockOpen, "Unlock the car", "Sends Unlock after your fingerprint", "open doors") { car(Command.UNLOCK) }
        else Item("Car", Icons.Outlined.Lock, "Lock the car", "Locks all doors", "secure") { car(Command.LOCK) },
        if (cooling) Item("Car", Icons.Outlined.AcUnit, "Stop cooling", "Turns the AC off", "ac climate air") { car(Command.AC_OFF) }
        else Item("Car", Icons.Outlined.AcUnit, "Start cooling", "Turns the AC on to cool the cabin", "ac climate air precool pre-cool") { car(Command.AC_ON) },
        Item("Car", Icons.Outlined.Campaign, "Find my car", "Honks and flashes the lights", "horn flash locate") { car(Command.FIND) },
        Item("Car", WIcons.Boot, "Open the boot", "Pops the tailgate", "tailgate trunk") { car(Command.TAILGATE) },
        Item("Car", WIcons.WindowUp, "Close the windows", "Raises all windows", "window up") { car(Command.WINDOWS_CLOSE) },
        Item("Car", WIcons.WindowDown, "Open the windows", "Lowers the front windows", "window down vent") { car(Command.WINDOWS_OPEN) },
        Item("Car", Icons.Outlined.Refresh, "Refresh from the car", "Asks the car for fresh data", "update reload sync") { onClose(); vm.refresh(force = true) },
        Item("Security", Icons.Outlined.Shield, if (prefs.guardOn) "Turn Guard off" else "Turn Guard on", "Alerts you if the car moves", "alarm watch") {
            onClose()
            Biometric.authenticate(activity, "Confirm it's you", if (prefs.guardOn) "Turn Guard off" else "Turn Guard on", onFail = { if (it != "Cancelled") vm.say(it) }) { vm.setGuard(!prefs.guardOn) }
        },
        Item("Go to", Icons.Outlined.DirectionsCar, "Home", "Battery, range, tyres at a glance", "car status") { go(Dest.HOME) },
        Item("Go to", Icons.Outlined.SettingsRemote, "Controls", "Lock, cooling, windows, boot", "remote") { go(Dest.CONTROLS) },
        Item("Go to", Icons.Outlined.Route, "Plan a trip", "Routes, hills, charging stops", "navigate route journey destination") { go(Dest.TRIPS, 0) },
        Item("Go to", Icons.Outlined.History, "Trip history", "What you drove and what it cost", "trips km efficiency") { go(Dest.TRIPS, 1) },
        Item("Go to", Icons.Outlined.EvStation, "Charging", "Sessions and what they cost", "charge cost price") { go(Dest.CHARGING) },
        Item("Go to", Icons.Outlined.MonitorHeart, "Health", "Warnings, tyres, batteries", "tyre tire 12v battery warning") { go(Dest.HEALTH) },
        Item("Settings", Icons.Outlined.Settings, "Settings", "Alerts, prices, PIN, account", "preferences") { go(Dest.SETTINGS) },
        Item("Settings", Icons.Outlined.EvStation, "Charge limit and alerts", "Set in Settings → Alerts", "target percent") { go(Dest.SETTINGS) },
        Item("Settings", Icons.Outlined.FileDownload, "Export my data", "Every reading as a CSV file", "csv excel backup") { go(Dest.SETTINGS) },
    )
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val shown = if (words.isEmpty()) items else items.filter { i ->
        val hay = "${i.title} ${i.hint} ${i.words} ${i.group}".lowercase()
        words.all { hay.contains(it) }
    }
    var cursor by remember { mutableIntStateOf(0) }
    LaunchedEffect(query) { cursor = 0 }
    LaunchedEffect(Unit) { focus.requestFocus() }

    WDrawer(onClose, tall = true) {
        // Search field: no label, a placeholder that says what it does, and the return key runs the top result.
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(52.dp).clip(RoundedCornerShape(8.dp)).background(Palette.surface).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, null, tint = Palette.muted, modifier = Modifier.size(20.dp))
            HGap(10.dp)
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Type a command or a screen…", color = Palette.faint, fontSize = 16.sp)
                BasicTextField(
                    query, { query = it }, singleLine = true,
                    textStyle = TextStyle(color = Palette.text, fontSize = 16.sp),
                    cursorBrush = SolidColor(Palette.cyan),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { shown.getOrNull(cursor)?.run?.invoke() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
        }
        Gap(8.dp)
        if (shown.isEmpty()) {
            Text("Nothing matches “${query.trim()}”", color = Palette.muted, fontSize = 14.sp, modifier = Modifier.padding(24.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().imePadding(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            var lastGroup = ""
            shown.forEachIndexed { i, item ->
                if (item.group != lastGroup) {
                    lastGroup = item.group
                    item(key = "g-${item.group}") {
                        Text(item.group.uppercase(), color = Palette.muted, fontFamily = Fonts.mono, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp,
                            modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 4.dp))
                    }
                }
                item(key = "i-${item.title}") {
                    val active = i == cursor
                    Row(
                        Modifier.padding(horizontal = 8.dp).fillMaxWidth().clip(RoundedCornerShape(6.dp))
                            .background(if (active && words.isNotEmpty()) Palette.surface else Color.Transparent)
                            .clickable { item.run() }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                            Icon(item.icon, null, tint = Palette.text, modifier = Modifier.size(21.dp))
                        }
                        HGap(12.dp)
                        Column(Modifier.weight(1f)) {
                            Text(item.title, color = Palette.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(item.hint, color = Palette.muted, fontSize = 12.sp, maxLines = 1)
                        }
                        if (active && words.isNotEmpty()) {
                            Box(Modifier.clip(RoundedCornerShape(3.dp)).border(1.dp, Palette.outline, RoundedCornerShape(3.dp)).padding(5.dp)) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardReturn, "Runs on Enter", tint = Palette.text, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
            item { Gap(24.dp) }
        }
    }
}
