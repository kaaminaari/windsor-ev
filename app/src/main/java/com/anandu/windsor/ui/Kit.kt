package com.anandu.windsor.ui

import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.EvStation
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ------------------------------------------------------------------ navigation

/** The app's screens. Each one answers a single question (see DESIGN.md). */
enum class Dest(val label: String, val icon: ImageVector, val inBar: Boolean = true) {
    HOME("Home", Icons.Outlined.DirectionsCar),
    CONTROLS("Controls", Icons.Outlined.SettingsRemote),
    TRIPS("Trips", Icons.Outlined.Route),
    CHARGING("Charging", Icons.Outlined.EvStation),
    HEALTH("Health", Icons.Outlined.MonitorHeart),
    // Reached from the gear at the top right of every screen.
    SETTINGS("Settings", Icons.Outlined.Settings, inBar = false),
}

/** Small pieces of navigation state that outlive a tab switch. */
object NavState {
    /** Trips tab: 0 = Plan, 1 = History. */
    var tripsMode by mutableIntStateOf(0)
}

/**
 * The black strip at the foot of the page, like the band of buttons under a car's screen. Every
 * tab is an icon over a mono caption; the selected one is full white with a small orange lamp
 * above it, the way a pressed hardware button lights up.
 */
@Composable
fun TabBar(selected: Dest, onSelect: (Dest) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val tabs = Dest.entries.filter { it.inBar }
    Column(Modifier.fillMaxWidth().background(Palette.night).navigationBarsPadding()) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(62.dp)) {
            val w = maxWidth / tabs.size
            val index = tabs.indexOf(selected).coerceAtLeast(0)
            val x by animateDpAsState(w * index, spring(dampingRatio = 0.82f, stiffness = 520f), label = "tabLamp")
            if (selected.inBar) Box(Modifier.offset(x = x + (w - 18.dp) / 2, y = 0.dp).size(18.dp, 3.dp).background(Palette.lime))
            Row(Modifier.fillMaxSize()) {
                tabs.forEach { d ->
                    val on = d == selected
                    val tint by animateColorAsState(if (on) Palette.onNight else Palette.onNightMuted, tween(160), label = "tabTint")
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().pressScale(interaction)
                            .selectable(selected = on, interactionSource = interaction, indication = null, role = Role.Tab) {
                                if (!on) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(d)
                            }
                            .semantics { contentDescription = d.label },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(d.icon, null, tint = tint, modifier = Modifier.size(23.dp))
                        Gap(4.dp)
                        Text(
                            d.label.uppercase(), color = tint, fontFamily = Fonts.mono, fontSize = 9.sp,
                            fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

// --------------------------------------------------------------------- top bar

/** A 42 dp square of raised paper holding one icon; [spinning] swaps the icon for a ring. */
@Composable
fun RoundIconButton(icon: ImageVector, description: String, onClick: () -> Unit, enabled: Boolean = true, spinning: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.size(42.dp).pressScale(interaction).clip(RoundedCornerShape(8.dp)).background(Palette.surface)
            .clickable(interaction, ripple(), enabled = enabled && !spinning, role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (spinning) CircularProgressIndicator(Modifier.size(17.dp), color = Palette.text, strokeWidth = 1.5.dp)
        else Icon(icon, description, tint = Palette.text, modifier = Modifier.size(21.dp))
    }
}

/** The same masthead on every screen: a serif title, one line under it, actions on the right. */
@Composable
fun TopBar(title: String, sub: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.Top) {
        if (onBack != null) {
            Box(Modifier.padding(top = 6.dp)) { RoundIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack) }
            HGap(12.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.text, fontFamily = Fonts.display, fontSize = 44.sp, lineHeight = 46.sp, letterSpacing = (-0.6).sp, maxLines = 1)
            if (sub != null) Text(sub, color = Palette.muted, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

// ---------------------------------------------------------------------- switch

/**
 * The app's switch, drawn as a hardware slider: a squared track, a paper knob, and a small lamp in
 * the knob that lights (orange, or the [accent] colour) when it is on. The knob springs across and
 * stretches a little while held; [pending] puts a ring in the knob while a command travels to the car.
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
    val pos by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 480f), label = "togglePos")
    val stretch by animateDpAsState(if (pressed) 5.dp else 0.dp, spring(stiffness = 700f), label = "toggleStretch")
    // Off reads as a printed outline with an ink knob (visible on paper); on is a solid black track with a paper knob.
    val track by animateColorAsState(if (checked) Palette.night else Palette.surfaceHigh, tween(200), label = "toggleTrack")
    val edge by animateColorAsState(if (checked) Palette.night else Palette.muted, tween(200), label = "toggleEdge")
    val knob by animateColorAsState(if (checked) Palette.surface else Palette.muted, tween(200), label = "toggleKnob")
    val lamp = if (accent == Palette.cyan || accent == Palette.text) Palette.lime else accent
    val lampAlpha by animateFloatAsState(if (checked) 1f else 0f, tween(200), label = "toggleLamp")
    val trackW = 52.dp
    val trackH = 30.dp
    val thumb = 24.dp
    // The whole 48 dp box takes the tap, not just the 30 dp track.
    Box(
        modifier.minimumInteractiveComponentSize().alpha(if (enabled) 1f else 0.4f)
            .toggleable(value = checked, interactionSource = interaction, indication = null, enabled = enabled && !pending, role = Role.Switch) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onChange(it)
            }
            .semantics {
                label?.let { contentDescription = it }
                stateDescription = if (pending) "Working" else if (checked) "On" else "Off"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(trackW, trackH).clip(RoundedCornerShape(7.dp)).background(track)
                .border(1.5.dp, edge, RoundedCornerShape(7.dp)),
        ) {
            val travel = trackW - 6.dp - thumb - stretch
            Box(
                Modifier.offset { IntOffset((3.dp + travel * pos.coerceIn(-0.05f, 1.05f)).roundToPx(), 3.dp.roundToPx()) }
                    .size(thumb + stretch, thumb).clip(RoundedCornerShape(5.dp)).background(knob),
                contentAlignment = Alignment.Center,
            ) {
                if (pending) CircularProgressIndicator(Modifier.size(12.dp), color = if (checked) Palette.text else Palette.surface, strokeWidth = 1.5.dp)
                else Box(Modifier.size(6.dp).alpha(lampAlpha).clip(RoundedCornerShape(1.dp)).background(lamp))
            }
        }
    }
}

// ------------------------------------------------------------------- segmented

/** Two or three choices set as words on a rule; an ink bar slides under the one picked. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(modifier.fillMaxWidth().height(46.dp)) {
        val w = maxWidth / options.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.8f, stiffness = 420f), label = "segX")
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(1.dp).background(Palette.hairline))
        Box(Modifier.align(Alignment.BottomStart).offset(x = x).width(w).height(2.dp).background(Palette.text))
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, option ->
                val color by animateColorAsState(if (i == selected) Palette.text else Palette.faint, tween(200), label = "segText")
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .selectable(selected = i == selected, interactionSource = interaction, indication = null, role = Role.Tab) {
                            if (i != selected) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(i)
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(option, color = color, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
            }
        }
    }
}

// ------------------------------------------------------------------ rows, tiles

/**
 * An icon in its slot, drawn in outline like a printed symbol. Ink by default; it takes its
 * colour only when the thing is on ([filled]) or when a caller marks it with a status colour.
 */
@Composable
fun IconChip(icon: ImageVector, tint: Color = Palette.cyan, size: Dp = 30.dp, filled: Boolean = false, pending: Boolean = false) {
    val neutral = tint == Palette.text || tint == Palette.cyan
    val fg by animateColorAsState(if (neutral) Palette.text else tint, tween(240), label = "chipFg")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (pending) CircularProgressIndicator(Modifier.size(size * 0.6f), color = Palette.text, strokeWidth = 1.5.dp)
        else Icon(icon, null, tint = fg, modifier = Modifier.size(minOf(size * 0.8f, 26.dp)))
        if (filled && !pending) {
            Box(Modifier.align(Alignment.TopEnd).size(6.dp).background(if (neutral) Palette.lime else tint))
        }
    }
}

/** One line in a section: icon, title, a line under it, and something on the right. */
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
            .then(if (onClick != null) Modifier.clip(RoundedCornerShape(4.dp)).clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconChip(icon, if (iconFilled) tint else Palette.text, filled = iconFilled)
        HGap(14.dp)
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = Palette.muted, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) {
            HGap(12.dp)
            trailing()
        }
    }
}

/** Home tile: one fact about the car, set like an index card; a tap opens the screen that owns it. */
@Composable
fun GlanceTile(icon: ImageVector, label: String, value: String, sub: String?, modifier: Modifier = Modifier, tint: Color = Palette.cyan, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val neutral = tint == Palette.cyan || tint == Palette.text
    Column(
        modifier.pressScale(interaction).glass()
            .clickable(interaction, ripple(), role = Role.Button, onClickLabel = "Open $label", onClick = onClick)
            .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (neutral) Palette.muted else tint, modifier = Modifier.size(16.dp))
            HGap(7.dp)
            Caption(label, Modifier.weight(1f), color = if (neutral) Palette.muted else tint, size = 10.sp)
            Icon(Icons.Outlined.NorthEast, null, tint = Palette.faint, modifier = Modifier.size(14.dp))
        }
        Column {
            Text(value, color = Palette.text, fontFamily = Fonts.display, fontSize = 27.sp, lineHeight = 30.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = tabular())
            Text(sub ?: " ", color = if (neutral) Palette.muted else tint, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A one-off command to the car (find, boot, windows): press it, it shows a ring until the car answers. */
@Composable
fun ActionTile(icon: ImageVector, label: String, sub: String, modifier: Modifier = Modifier, tint: Color = Palette.cyan, enabled: Boolean = true, pending: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier.alpha(if (enabled || pending) 1f else 0.45f).pressScale(interaction).glass()
            .clickable(interaction, ripple(), enabled = enabled && !pending, role = Role.Button, onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        IconChip(icon, Palette.text, size = 28.dp, pending = pending)
        Column {
            Text(label, color = Palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(if (pending) "Sending to car…" else sub, color = Palette.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Counts up to [target] when it changes, so a new value rolls in instead of snapping. */
@Composable
fun rollingInt(target: Int): Int {
    val v by animateIntAsState(target, tween(900, easing = FastOutSlowInEasing), label = "roll")
    return v
}

// ------------------------------------------------------------------- buttons

/** Full-width ink button; [color] fills it instead (red for destructive). */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Palette.night, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.fillMaxWidth().height(54.dp).alpha(if (enabled) 1f else 0.4f).pressScale(interaction).clip(RoundedCornerShape(8.dp)).background(color)
            .clickable(interaction, ripple(color = Palette.ink), enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Palette.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}

/** Full-width outlined button for the second choice. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.fillMaxWidth().height(50.dp).pressScale(interaction).clip(RoundedCornerShape(8.dp)).border(1.dp, Palette.outline, RoundedCornerShape(8.dp))
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Palette.text, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
}

// ---------------------------------------------------------------- confirm sheet

/** Bottom sheet that explains a risky command before sending it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmSheet(icon: ImageVector, title: String, text: String, confirmLabel: String, tint: Color = Palette.amber, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    WDrawer(onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
                HGap(8.dp)
                Caption("Check before sending", color = tint)
            }
            Text(title, color = Palette.text, fontFamily = Fonts.display, fontSize = 34.sp, lineHeight = 38.sp)
            Text(text, color = Palette.muted, fontSize = 15.sp, lineHeight = 21.sp)
            Gap(8.dp)
            PrimaryButton(confirmLabel, onClick = { onDismiss(); onConfirm() }, color = if (tint == Palette.red) Palette.red else Palette.night)
            SecondaryButton("Cancel", onClick = onDismiss)
        }
    }
}

/** A choice chip: an outlined tag that fills with ink when picked. */
@Composable
fun WChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier) =
    FilterChip(
        selected = selected, onClick = onClick, label = label, modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = selected,
            borderColor = Palette.outline, selectedBorderColor = Palette.text,
            borderWidth = 1.dp, selectedBorderWidth = 1.dp,
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent, labelColor = Palette.text,
            selectedContainerColor = Palette.night, selectedLabelColor = Palette.ink,
        ),
    )
