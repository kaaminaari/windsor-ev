package com.anandu.windsor.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.R
import com.anandu.windsor.security.Biometric
import com.anandu.windsor.work.Command

/** What a risky command says before it is sent. */
private class Ask(val icon: ImageVector, val title: String, val text: String, val confirm: String, val command: Command)

/**
 * Controls answers "do something to the car". Things that stay on are switches (cooling, seat
 * ventilation, Guard); one-off commands are buttons (find, boot, windows). The lock is a slide,
 * because it is the one you least want to do by accident. Every command asks for a fingerprint.
 */
@Composable
fun ControlsScreen(vm: AppViewModel, onOpen: (Dest) -> Unit) {
    val account by vm.account.collectAsState()
    val latest by vm.latest.collectAsState()
    val busy by vm.busy.collectAsState()
    val caps by vm.capabilities.collectAsState()
    val prefs by vm.prefs.collectAsState()
    var ask by remember { mutableStateOf<Ask?>(null) }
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
        TopBar("Controls", busy ?: r?.let { "Car last heard from ${Fmt.ago(it.timeMs)}" }) {
            RoundIconButton(Icons.Rounded.Search, "Search commands", { CommandMenu.open = true })
            RoundIconButton(Icons.Rounded.Refresh, "Refresh from car", { vm.refresh(force = true) }, spinning = busy != null)
            RoundIconButton(Icons.Rounded.Settings, "Settings", { onOpen(Dest.SETTINGS) })
        }

        if (r == null) {
            GlassCard { Muted("No reading from the car yet. Open Home and pull down to refresh.") }
            return@Column
        }

        val open = r.openItems.split(',').map { it.trim() }.filter { it.isNotBlank() }
        val bootOpen = "Boot" in open
        val windowsOpen = open.any { it.endsWith("window") }
        val climate = r.climateOn == true
        val seatsOn = (r.seatLevelDriver ?: 0) > 0

        // The car with its state, so each command's effect shows right here.
        Box(Modifier.fillMaxWidth().height(170.dp)) {
            Image(painterResource(R.drawable.windsor_celadon), "Your Windsor", Modifier.fillMaxSize().padding(start = 40.dp), contentScale = ContentScale.Fit)
            Column(Modifier.align(Alignment.TopStart), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (r.locked) {
                    true -> StatusChip("Locked", Tone.GREEN, Icons.Rounded.Lock)
                    false -> StatusChip("Unlocked", Tone.AMBER, Icons.Rounded.LockOpen)
                    null -> {}
                }
                if (climate) StatusChip("Cooling", Tone.CYAN, Icons.Rounded.AcUnit)
                if (open.isNotEmpty()) StatusChip(if (open.size == 1) "${open[0]} open" else "${open.size} open", Tone.AMBER)
            }
        }

        if (!hasPin) {
            GlassCard(padding = 8.dp) {
                ListRow(
                    Icons.Rounded.Pin, "Add your MG app PIN", "Controls stay off until the 4-digit PIN is saved in Settings",
                    tint = Palette.amber, onClick = { onOpen(Dest.SETTINGS) },
                    trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = Palette.faint) },
                )
            }
        }

        SlideToLock(locked = r.locked, busy = pending(Command.LOCK, Command.UNLOCK), enabled = idle) {
            send(if (r.locked == true) Command.UNLOCK else Command.LOCK)
        }

        // ------------------------------------------------------------ comfort: switches
        SectionHeader("Comfort", "Stays on until you switch it off")
        GlassCard(Modifier.appear(0), padding = 12.dp) {
            val coolingBusy = pending(Command.AC_ON, Command.AC_OFF)
            ListRow(
                Icons.Rounded.AcUnit, "Cabin cooling",
                when {
                    coolingBusy -> "Sending to car…"
                    climate -> "AC is running" + (r.interiorTemp?.let { " · $it°C inside" } ?: "")
                    else -> r.interiorTemp?.let { "Off · $it°C inside" } ?: "Off"
                },
                tint = Palette.lime, iconFilled = climate, enabled = idle || coolingBusy,
                onClick = { send(if (climate) Command.AC_OFF else Command.AC_ON) }.takeIf { idle },
            ) {
                WToggle(climate, { send(if (it) Command.AC_ON else Command.AC_OFF) }, enabled = idle || coolingBusy, pending = coolingBusy, accent = Palette.lime, label = "Cabin cooling")
            }
            HorizontalDivider(Modifier.padding(start = 54.dp), color = Palette.hairline)
            val seatsBusy = pending(Command.SEATS_ON, Command.SEATS_OFF)
            val seatAsk = Ask(
                WIcons.SeatVent, "Try seat ventilation?",
                "MG has no ventilation command, so this sends its heated-seat command (high, both front seats) to see whether your car uses it for ventilation. It may do nothing. Works best with cooling on.",
                "Try it", Command.SEATS_ON,
            )
            ListRow(
                WIcons.SeatVent, "Seat ventilation",
                when { seatsBusy -> "Sending to car…"; seatsOn -> "On, both front seats"; else -> "Off · experimental" },
                tint = Palette.lime, iconFilled = seatsOn, enabled = idle || seatsBusy,
                onClick = { if (seatsOn) send(Command.SEATS_OFF) else ask = seatAsk }.takeIf { idle },
            ) {
                WToggle(seatsOn, { if (it) ask = seatAsk else send(Command.SEATS_OFF) }, enabled = idle || seatsBusy, pending = seatsBusy, accent = Palette.lime, label = "Seat ventilation")
            }
        }

        // ------------------------------------------------------------ security: switch
        SectionHeader("Security", "Watches the car while you are away")
        GlassCard(Modifier.appear(1), padding = 12.dp) {
            fun guard(on: Boolean) = secure(if (on) "Turn Guard on" else "Turn Guard off") { vm.setGuard(on) }
            ListRow(
                Icons.Rounded.Shield, "Guard",
                if (prefs.guardOn) "On · alerts you if the car moves or switches on" else "Off · alert me if the car moves",
                tint = Palette.green, iconFilled = prefs.guardOn, onClick = { guard(!prefs.guardOn) },
            ) { WToggle(prefs.guardOn, { guard(it) }, accent = Palette.green, label = "Guard") }
        }

        // ------------------------------------------------------------ one-off commands: buttons
        SectionHeader("Quick commands", "Each takes 10–30 seconds to reach the car")
        Column(Modifier.appear(2), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(Icons.Rounded.Campaign, "Find my car", "Honks and flashes", Modifier.weight(1f), enabled = idle, pending = pending(Command.FIND)) { send(Command.FIND) }
                ActionTile(
                    WIcons.Boot, "Open boot", if (bootOpen) "Boot is open" else "Pops the boot", Modifier.weight(1f),
                    tint = Palette.amber, enabled = idle, pending = pending(Command.TAILGATE),
                ) { ask = Ask(WIcons.Boot, "Open the boot?", "The boot pops open and stays open. You close it by hand.", "Open boot", Command.TAILGATE) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(
                    WIcons.WindowUp, "Close windows", if (windowsOpen) "Some are open" else "All closed", Modifier.weight(1f),
                    enabled = idle, pending = pending(Command.WINDOWS_CLOSE),
                ) { send(Command.WINDOWS_CLOSE) }
                ActionTile(
                    WIcons.WindowDown, "Open windows", "Lets the heat out", Modifier.weight(1f),
                    tint = Palette.amber, enabled = idle, pending = pending(Command.WINDOWS_OPEN),
                ) { ask = Ask(WIcons.WindowDown, "Open the front windows?", "Both front windows go down. If it rains, the cabin gets wet.", "Open windows", Command.WINDOWS_OPEN) }
            }
        }
        Muted(
            if (caps.tailgate) "Commands go through MG's servers to the car. The screen updates once the car confirms."
            else "Boot and windows aren't listed in your car's MG profile, so MG may refuse them.",
        )
        Gap(8.dp)
    }

    ask?.let { a ->
        ConfirmSheet(a.icon, a.title, a.text, a.confirm, onConfirm = { send(a.command) }, onDismiss = { ask = null })
    }
}

/** Section heading: bold title with a small muted line under it. */
@Composable
internal fun SectionHeader(title: String, sub: String? = null) {
    Column(Modifier.padding(top = 10.dp, start = 4.dp)) {
        Text(title.uppercase(), color = Palette.muted, fontFamily = Fonts.display, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.3.sp)
        if (sub != null) Text(sub, color = Palette.faint, fontSize = 13.sp)
    }
}
