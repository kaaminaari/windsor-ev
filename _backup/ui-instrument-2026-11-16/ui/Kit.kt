package com.anandu.windsor.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ------------------------------------------------------------------ navigation

/** The app's screens. Each one answers a single question (see DESIGN.md). */
enum class Dest(val label: String, val icon: ImageVector, val inBar: Boolean = true) {
    HOME("Home", Icons.Rounded.DirectionsCar),
    CONTROLS("Controls", Icons.Rounded.SettingsRemote),
    TRIPS("Trips", Icons.Rounded.Route),
    CHARGING("Charging", Icons.Rounded.EvStation),
    HEALTH("Health", Icons.Rounded.MonitorHeart),
    // Reached from the gear at the top right of every screen.
    SETTINGS("Settings", Icons.Rounded.Settings, inBar = false),
}

/** Small pieces of navigation state that outlive a tab switch. */
object NavState {
    /** Trips tab: 0 = Plan, 1 = History. */
    var tripsMode by mutableIntStateOf(0)
}

/**
 * Docked tab bar, like the row of buttons under a car's screen: every tab shows its icon and its
 * name, and a short aqua line slides over the selected one. A hairline separates it from the page.
 */
@Composable
fun TabBar(selected: Dest, onSelect: (Dest) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val tabs = Dest.entries.filter { it.inBar }
    Column(Modifier.fillMaxWidth().background(Palette.background).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.hairline))
        BoxWithConstraints(Modifier.fillMaxWidth().height(64.dp)) {
            val w = maxWidth / tabs.size
            val x by animateDpAsState(w * tabs.indexOf(selected).coerceAtLeast(0), spring(dampingRatio = 0.8f, stiffness = 500f), label = "tabLine")
            Box(Modifier.offset(x = x + (w - 28.dp) / 2).width(28.dp).height(3.dp).clip(RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp)).background(Palette.cyan))
            Row(Modifier.fillMaxSize()) {
                tabs.forEach { d ->
                    val on = d == selected
                    val tint by animateColorAsState(if (on) Palette.cyan else Palette.faint, tween(200), label = "tabTint")
                    val label by animateColorAsState(if (on) Palette.text else Palette.faint, tween(200), label = "tabLabel")
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().pressScale(interaction)
                            .selectable(selected = on, interactionSource = interaction, indication = null, role = Role.Tab) {
                                if (!on) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(d)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(d.icon, null, tint = tint, modifier = Modifier.size(24.dp))
                        Gap(3.dp)
                        Text(d.label, color = label, fontFamily = Fonts.display, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
    }
}

// --------------------------------------------------------------------- top bar

/** Round 44 dp button for the top bar; [spinning] swaps the icon for a progress ring. */
@Composable
fun RoundIconButton(icon: ImageVector, description: String, onClick: () -> Unit, enabled: Boolean = true, spinning: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.size(44.dp).pressScale(interaction).clip(RoundedCornerShape(12.dp))
            .clickable(interaction, ripple(), enabled = enabled && !spinning, role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (spinning) CircularProgressIndicator(Modifier.size(18.dp), color = Palette.cyan, strokeWidth = 2.dp)
        else Icon(icon, description, tint = Palette.text, modifier = Modifier.size(24.dp))
    }
}

/** The same header on every screen: title and one line under it on the left, actions on the right. */
@Composable
fun TopBar(title: String, sub: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
            HGap(12.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.text, fontFamily = Fonts.display, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (sub != null) Text(sub, color = Palette.muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

// ---------------------------------------------------------------------- switch

/**
 * The app's switch. The thumb springs across and stretches a little while held; [pending] puts a
 * small ring in the thumb while a command is on its way to the car (10–30 s), and locks the switch.
 */
@Composable
fun WToggle(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pending: Boolean = false,
    accent: Color = Palette.cyan,
    label: String? = null,
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pos by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 480f), label = "togglePos")
    val stretch by animateDpAsState(if (pressed) 6.dp else 0.dp, spring(stiffness = 700f), label = "toggleStretch")
    val track by animateColorAsState(if (checked) accent else Palette.surfaceHigh, tween(220), label = "toggleTrack")
    val edge by animateColorAsState(if (checked) Color.Transparent else Palette.outline, tween(220), label = "toggleEdge")
    val trackW = 54.dp
    val thumb = 26.dp
    Box(
        modifier.size(trackW, 32.dp).alpha(if (enabled) 1f else 0.4f).clip(CircleShape).background(track).border(1.dp, edge, CircleShape)
            .toggleable(value = checked, interactionSource = interaction, indication = null, enabled = enabled && !pending, role = Role.Switch) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onChange(it)
            }
            .semantics {
                label?.let { contentDescription = it }
                stateDescription = if (pending) "Working" else if (checked) "On" else "Off"
            },
    ) {
        val travel = trackW - 6.dp - thumb - stretch
        Box(
            Modifier.offset { IntOffset((3.dp + travel * pos.coerceIn(-0.05f, 1.05f)).roundToPx(), 3.dp.roundToPx()) }
                .size(thumb + stretch, thumb).clip(CircleShape).background(if (checked) Palette.ink else Palette.text),
            contentAlignment = Alignment.Center,
        ) {
            if (pending) CircularProgressIndicator(Modifier.size(14.dp), color = if (checked) accent else Palette.faint, strokeWidth = 2.dp)
        }
    }
}

// ------------------------------------------------------------------- segmented

/** Two or three choices in a pill; the aqua thumb slides to the one picked. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp)).background(Palette.surface).padding(4.dp)) {
        val w = maxWidth / options.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.78f, stiffness = 420f), label = "segX")
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().clip(RoundedCornerShape(9.dp)).background(Palette.surfaceHigh))
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, option ->
                val color by animateColorAsState(if (i == selected) Palette.text else Palette.faint, tween(200), label = "segText")
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(9.dp))
                        .selectable(selected = i == selected, interactionSource = interaction, indication = null, role = Role.Tab) {
                            if (i != selected) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(i)
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(option, color = color, fontFamily = Fonts.display, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            }
        }
    }
}

// ------------------------------------------------------------------ rows, tiles

/**
 * An icon in its slot. Calm (grey) icons stand bare, the way dashboard symbols do; a coloured
 * icon gets a faint tinted square, and [filled] (the thing is on) fills the square.
 */
@Composable
fun IconChip(icon: ImageVector, tint: Color = Palette.cyan, size: Dp = 40.dp, filled: Boolean = false, pending: Boolean = false) {
    val calm = tint == Palette.text && !filled
    val bg by animateColorAsState(if (filled) tint else if (calm) Color.Transparent else tint.copy(alpha = 0.13f), tween(240), label = "chipBg")
    val fg by animateColorAsState(if (filled) Palette.ink else if (calm) Palette.muted else tint, tween(240), label = "chipFg")
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.25f)).background(bg), contentAlignment = Alignment.Center) {
        if (pending) CircularProgressIndicator(Modifier.size(size * 0.45f), color = fg, strokeWidth = 2.dp)
        else Icon(icon, null, tint = fg, modifier = Modifier.size(size * (if (calm) 0.62f else 0.55f)))
    }
}

/** One line in a card: icon, title, a line under it, and something on the right (a switch, a value, a chevron). */
@Composable
fun ListRow(
    icon: ImageVector,
    title: String,
    sub: String? = null,
    tint: Color = Palette.cyan,
    iconFilled: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f)
            .then(if (onClick != null) Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconChip(icon, if (iconFilled) tint else Palette.text, filled = iconFilled)
        HGap(14.dp)
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = Palette.muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) {
            HGap(12.dp)
            trailing()
        }
    }
}

/** Home-screen tile: one fact about the car, and a tap takes you to the screen that owns it. */
@Composable
fun GlanceTile(icon: ImageVector, label: String, value: String, sub: String?, modifier: Modifier = Modifier, tint: Color = Palette.cyan, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier.pressScale(interaction).glass(TileShape)
            .clickable(interaction, ripple(), role = Role.Button, onClickLabel = "Open $label", onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (tint == Palette.cyan) Palette.muted else tint, modifier = Modifier.size(20.dp))
            HGap(8.dp)
            Text(label.uppercase(), color = Palette.muted, fontFamily = Fonts.display, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.weight(1f), maxLines = 1)
            Icon(Icons.Rounded.ChevronRight, null, tint = Palette.faint, modifier = Modifier.size(18.dp))
        }
        Column {
            Text(value, color = Palette.text, fontFamily = Fonts.display, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = tabular())
            Text(sub ?: " ", color = if (tint == Palette.cyan) Palette.muted else tint, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A one-off command to the car (find, boot, windows): press it, it shows a ring until the car answers. */
@Composable
fun ActionTile(icon: ImageVector, label: String, sub: String, modifier: Modifier = Modifier, tint: Color = Palette.cyan, enabled: Boolean = true, pending: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier.alpha(if (enabled || pending) 1f else 0.45f).pressScale(interaction).glass(TileShape)
            .clickable(interaction, ripple(), enabled = enabled && !pending, role = Role.Button, onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconChip(icon, if (pending) Palette.cyan else Palette.text, size = 36.dp, pending = pending)
        Column {
            Text(label, color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Text(if (pending) "Sending to car…" else sub, color = Palette.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Counts up to [target] when it changes, so a new battery % rolls in instead of snapping. */
@Composable
fun rollingInt(target: Int): Int {
    val v by animateIntAsState(target, tween(900, easing = FastOutSlowInEasing), label = "roll")
    return v
}

// ---------------------------------------------------------------- confirm sheet

/** Bottom sheet that explains a risky command before sending it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmSheet(icon: ImageVector, title: String, text: String, confirmLabel: String, tint: Color = Palette.amber, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    WDrawer(onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconChip(icon, tint, size = 56.dp)
            Text(title, color = Palette.text, fontFamily = Fonts.display, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(text, color = Palette.muted, fontSize = 14.sp, textAlign = TextAlign.Center)
            Gap(4.dp)
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier.fillMaxWidth().height(54.dp).pressScale(interaction).clip(RoundedCornerShape(14.dp)).background(tint)
                    .clickable(interaction, ripple(), role = Role.Button) { onDismiss(); onConfirm() },
                contentAlignment = Alignment.Center,
            ) { Text(confirmLabel, color = Palette.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            Box(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) { Text("Cancel", color = Palette.muted, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
        }
    }
}

/** A choice chip with no outline: a flat grey tag that turns aqua-tinted when picked. */
@Composable
fun WChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier) =
    androidx.compose.material3.FilterChip(
        selected = selected, onClick = onClick, label = label, modifier = modifier,
        shape = RoundedCornerShape(8.dp), border = null,
        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
            containerColor = Palette.surfaceHigh, labelColor = Palette.muted,
            selectedContainerColor = Palette.cyan.copy(alpha = 0.16f), selectedLabelColor = Palette.cyan,
        ),
    )
