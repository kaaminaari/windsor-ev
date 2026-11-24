package com.anandu.windsor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AirlineSeatReclineNormal
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Window
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.R
import com.anandu.windsor.work.Command
import com.anandu.windsor.security.Biometric
import androidx.compose.ui.platform.LocalContext

/**
 * Second tab: everything that sends a command to the car, as large two-column tiles.
 * Risky commands (unlock, boot, opening windows, the experimental seat command) confirm inside
 * their own tile first.
 */
@Composable
fun ControlsScreen(vm: AppViewModel, onOpenSettings: () -> Unit) {
    val account by vm.account.collectAsState()
    val latest by vm.latest.collectAsState()
    val busy by vm.busy.collectAsState()
    val caps by vm.capabilities.collectAsState()
    val prefs by vm.prefs.collectAsState()
    var confirm by remember { mutableStateOf<Command?>(null) }
    val r = latest
    val hasPin = account?.pinHash != null
    val idle = busy == null && hasPin
    fun pending(vararg cmds: Command) = cmds.any { busy == "${it.label}…" }
    val activity = LocalContext.current as androidx.fragment.app.FragmentActivity
    // Every command needs a fingerprint/face check first (one check covers the next minute).
    fun secure(what: String, action: () -> Unit) = Biometric.authenticate(
        activity, "Confirm it's you", what,
        onFail = { if (it != "Cancelled") vm.say(it) },
        onSuccess = action,
    )
    fun send(cmd: Command) = secure(cmd.label) { vm.run(cmd) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ScreenTitle("Controls", busy ?: r?.let { "Updated ${Fmt.ago(it.timeMs)}" })
            }
            IconBox(Icons.Filled.Refresh, "Refresh from car", { vm.refresh(force = true) }, enabled = busy == null, spinning = busy != null)
            androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
            IconBox(Icons.Filled.AccountCircle, "Profile and settings", onOpenSettings)
        }

        if (r == null) {
            GlassCard { Muted("No reading from the car yet. Open the Car tab and tap refresh.") }
            return@Column
        }

        val open = r.openItems.split(',').map { it.trim() }.filter { it.isNotBlank() }
        val bootOpen = "Boot" in open
        val windowsOpen = open.any { it.endsWith("window") }
        val climate = r.climateOn == true
        val seatsOn = (r.seatLevelDriver ?: 0) > 0

        // The car with its state, so each command's effect is visible right here.
        Box(Modifier.fillMaxWidth().height(180.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val cy = size.height * 0.9f
                drawOval(
                    Brush.radialGradient(listOf(Palette.glow.copy(alpha = 0.16f), Color.Transparent), Offset(size.width * 0.55f, cy), size.width * 0.45f),
                    Offset(size.width * 0.1f, cy - size.height * 0.08f), Size(size.width * 0.9f, size.height * 0.16f),
                )
            }
            Image(painterResource(R.drawable.windsor_celadon), "Your Windsor", Modifier.fillMaxSize().padding(start = 30.dp), contentScale = ContentScale.Fit)
            Column(Modifier.align(Alignment.TopStart), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (r.locked) {
                    true -> StatusChip("Locked", Tone.GREEN, Icons.Filled.Lock)
                    false -> StatusChip("Unlocked", Tone.AMBER, Icons.Filled.LockOpen)
                    null -> {}
                }
                if (climate) StatusChip("AC on", Tone.CYAN, Icons.Filled.AcUnit)
                if (open.isNotEmpty()) StatusChip("${open.size} open", Tone.AMBER)
            }
        }

        if (!hasPin) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.cyan.copy(alpha = 0.08f))
                    .clickable(onClick = onOpenSettings).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Add your 4-digit MG app PIN in Settings to use these.", color = Palette.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.cyan)
            }
        }

        fun confirmBar(cmd: Command, text: String, label: String): (@Composable ColumnScope.() -> Unit)? =
            if (confirm == cmd) ({ ConfirmBar(text, label, { confirm = null; send(cmd) }, { confirm = null }) }) else null

        // The one control people reach for most. A deliberate slide (then the fingerprint check) replaces the confirm step.
        SlideToLock(
            locked = r.locked,
            busy = pending(Command.LOCK, Command.UNLOCK),
            enabled = idle,
        ) { send(if (r.locked == true) Command.UNLOCK else Command.LOCK) }

        SectionHeader("Security", "Guard, find and boot")
        TilePair(
            {
                ControlTile(
                    icon = Icons.Outlined.Shield, label = if (prefs.guardOn) "Guard on" else "Guard",
                    sub = if (prefs.guardOn) "Alerts if it moves" else "Alert me if it moves",
                    modifier = it, active = prefs.guardOn, accent = Palette.green,
                    onClick = { secure(if (prefs.guardOn) "Turn Guard off" else "Turn Guard on") { vm.setGuard(!prefs.guardOn) } },
                )
            },
            {
                ControlTile(
                    icon = Icons.Outlined.Lightbulb, label = "Find car", sub = "Flash lights & horn",
                    modifier = it, pending = pending(Command.FIND), enabled = idle,
                    onClick = { send(Command.FIND) },
                )
            },
        )
        TilePair(
            {
                ControlTile(
                    icon = Icons.Outlined.Upload, label = "Boot", sub = if (bootOpen) "Boot is open" else "Release the boot",
                    modifier = it, active = bootOpen, accent = Palette.amber, pending = pending(Command.TAILGATE), enabled = idle,
                    onClick = { confirm = Command.TAILGATE },
                    extra = confirmBar(Command.TAILGATE, "Pops the boot open. Close it by hand.", "Open boot"),
                )
            },
            {
                ControlTile(
                    icon = Icons.Outlined.Window, label = "Close windows", sub = if (windowsOpen) "Some are open" else "All closed",
                    modifier = it, pending = pending(Command.WINDOWS_CLOSE), enabled = idle,
                    onClick = { send(Command.WINDOWS_CLOSE) },
                )
            },
        )

        SectionHeader("Comfort", "Cool the cabin before you get in")
        TilePair(
            {
                ControlTile(
                    icon = if (climate) Icons.Outlined.Air else Icons.Filled.AcUnit,
                    label = if (climate) "Cooling" else "Pre-cool",
                    sub = if (climate) "AC running · tap to stop" else r.interiorTemp?.let { "Cabin $it°C" } ?: "Start the AC",
                    modifier = it, active = climate, accent = Palette.lime, pending = pending(Command.AC_ON, Command.AC_OFF), enabled = idle,
                    onClick = { send(if (climate) Command.AC_OFF else Command.AC_ON) },
                )
            },
            {
                ControlTile(
                    icon = Icons.Filled.AirlineSeatReclineNormal, label = "Seats",
                    sub = if (seatsOn) "Ventilation on · tap to stop" else "Ventilation (experimental)",
                    modifier = it, active = seatsOn, accent = Palette.lime, pending = pending(Command.SEATS_ON, Command.SEATS_OFF), enabled = idle,
                    onClick = { if (seatsOn) send(Command.SEATS_OFF) else confirm = Command.SEATS_ON },
                    extra = confirmBar(
                        Command.SEATS_ON,
                        "Sends MG's heated-seat command (high, both front seats) to see if your car uses it for ventilation. May do nothing. Best with the AC on.",
                        "Try it",
                    ),
                )
            },
        )
        TilePair(
            {
                ControlTile(
                    icon = Icons.Outlined.Air, label = "Open windows", sub = "Let the heat out",
                    modifier = it, active = windowsOpen, accent = Palette.amber, pending = pending(Command.WINDOWS_OPEN), enabled = idle,
                    onClick = { confirm = Command.WINDOWS_OPEN },
                    extra = confirmBar(Command.WINDOWS_OPEN, "Opens the front windows. Rain gets in.", "Open"),
                )
            },
            { Box(it) },
        )
        Muted(
            if (caps.tailgate) "Commands go through MG's servers to the car, so each takes 10–30 seconds. The screen updates once the car confirms."
            else "Boot and windows aren't listed in your car's MG profile, so MG may refuse them.",
        )
        Gap(8.dp)
    }
}

@Composable
private fun TilePair(left: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        left(Modifier.weight(1f))
        right(Modifier.weight(1f))
    }
}

/** Section heading in the reference's style: bold title with a small muted line under it. */
@Composable
internal fun SectionHeader(title: String, sub: String? = null) {
    Column(Modifier.padding(top = 6.dp)) {
        Text(title, color = Palette.text, fontFamily = Fonts.display, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (sub != null) Text(sub, color = Palette.muted, fontSize = 12.sp)
    }
}

