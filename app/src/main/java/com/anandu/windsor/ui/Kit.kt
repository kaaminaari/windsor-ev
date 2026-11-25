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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.heading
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

@Composable
fun TabBar(selected: Dest, onSelect: (Dest) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val tabs = Dest.entries.filter { it.inBar }
    Column(Modifier.fillMaxWidth().background(Palette.night).navigationBarsPadding()) {
        Rule()
        Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 6.dp, vertical = 4.dp)) {
            tabs.forEach { d ->
                val on = d == selected
                val accent = if (d == Dest.TRIPS && NavState.tripsMode == 0) Palette.blue else Palette.cyan
                val tint by animateColorAsState(if (on) accent else Palette.onNightMuted, tween(160), label = "tabTint")
                val highlight by animateColorAsState(if (on) accent else Color.Transparent, tween(160), label = "tabHighlight")
                val interaction = remember { MutableInteractionSource() }
                Column(
                    Modifier.weight(1f).heightIn(min = 56.dp).pressScale(interaction)
                        .clip(TileShape)
                        .selectable(selected = on, interactionSource = interaction, indication = ripple(), role = Role.Tab) {
                            if (!on) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(d)
                        }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.width(24.dp).height(2.dp).background(highlight, ChipShape))
                    Box(
                        Modifier.width(44.dp).height(28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(d.icon, null, tint = tint, modifier = Modifier.size(20.dp))
                    }
                    Gap(3.dp)
                    Text(
                        d.label, color = tint, fontSize = 11.sp, lineHeight = 14.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

// --------------------------------------------------------------------- top bar

/** An icon action with a full-size touch target. */
@Composable
fun RoundIconButton(icon: ImageVector, description: String, onClick: () -> Unit, enabled: Boolean = true, spinning: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val face = androidx.compose.ui.graphics.Brush.verticalGradient(
        if (pressed) listOf(Palette.night, Palette.surface) else listOf(Palette.surfaceHigh, Palette.surface)
    )
    Box(
        Modifier.size(48.dp).pressScale(interaction).clip(ButtonShape).background(face)
            .border(1.dp, if (pressed) Palette.cyan else Palette.hairline, ButtonShape)
            .clickable(interaction, ripple(), enabled = enabled && !spinning, role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (spinning) CircularProgressIndicator(Modifier.size(17.dp), color = Palette.cyan, strokeWidth = 1.5.dp)
        else Icon(icon, description, tint = if (enabled) Palette.text else Palette.faint.copy(alpha = .6f), modifier = Modifier.size(21.dp))
    }
}

/** Screen title, optional supporting text, and actions. */
@Composable
fun TopBar(title: String, sub: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.Top) {
        if (onBack != null) {
            RoundIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
            HGap(12.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                title, Modifier.semantics { heading() }, color = Palette.text, fontFamily = Fonts.display,
                fontSize = 34.sp, lineHeight = 37.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.7).sp,
            )
            if (sub != null) Text(sub, color = Palette.muted, fontSize = 14.sp, lineHeight = 19.sp)
        }
        Row(Modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

// ---------------------------------------------------------------------- switch

/** [pending] keeps the switch busy while the car answers. */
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
    val track by animateColorAsState(if (checked) accent.copy(alpha = 0.22f) else Palette.surfaceHigh, tween(200), label = "toggleTrack")
    val edge by animateColorAsState(if (checked) accent.copy(alpha = 0.62f) else Palette.outline, tween(200), label = "toggleEdge")
    val knob by animateColorAsState(if (checked) accent else Palette.faint, tween(200), label = "toggleKnob")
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
            Modifier.size(trackW, trackH).clip(CircleShape).background(track).border(1.5.dp, edge, CircleShape),
        ) {
            val travel = trackW - 6.dp - thumb - stretch
            Box(
                Modifier.offset { IntOffset((3.dp + travel * pos.coerceIn(-0.05f, 1.05f)).roundToPx(), 3.dp.roundToPx()) }
                    .size(thumb + stretch, thumb).clip(CircleShape).background(knob),
                contentAlignment = Alignment.Center,
            ) {
                if (pending) CircularProgressIndicator(Modifier.size(12.dp), color = Palette.ink, strokeWidth = 1.5.dp)
            }
        }
    }
}

// ------------------------------------------------------------------- segmented

/** A group of related views with one active choice. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Row(modifier.fillMaxWidth().glass(ButtonShape).selectableGroup().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, option ->
            val on = i == selected
            val color by animateColorAsState(if (on) Palette.cyan else Palette.muted, tween(200), label = "segmentText")
            val fill by animateColorAsState(if (on) Palette.cyan.copy(alpha = 0.13f) else Color.Transparent, tween(200), label = "segmentFill")
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(ChipShape).background(fill)
                    .selectable(selected = on, interactionSource = interaction, indication = ripple(), role = Role.Tab) {
                        if (!on) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(i)
                    }
                    .padding(horizontal = 4.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(option, color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
    }
}

// ------------------------------------------------------------------ rows, tiles

@Composable
fun IconChip(icon: ImageVector, tint: Color = Palette.cyan, size: Dp = 30.dp, filled: Boolean = false, pending: Boolean = false) {
    val neutral = tint == Palette.text || tint == Palette.cyan
    val fg by animateColorAsState(if (neutral) Palette.cyan else tint, tween(240), label = "chipFg")
    Box(Modifier.size(size).background(fg.copy(alpha = 0.10f), ChipShape), contentAlignment = Alignment.Center) {
        if (pending) CircularProgressIndicator(Modifier.size(size * 0.6f), color = fg, strokeWidth = 1.5.dp)
        else Icon(icon, null, tint = fg, modifier = Modifier.size(minOf(size * 0.8f, 26.dp)))
        if (filled && !pending) {
            Box(Modifier.align(Alignment.TopEnd).size(6.dp).background(if (neutral) Palette.lime else tint, CircleShape))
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
            .then(if (onClick != null) Modifier.clip(ChipShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick) else Modifier)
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

/** A dashboard reading that opens its detail screen. */
@Composable
fun GlanceTile(icon: ImageVector, label: String, value: String, sub: String?, modifier: Modifier = Modifier, tint: Color = Palette.cyan, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val neutral = tint == Palette.cyan || tint == Palette.text
    Column(
        modifier.heightIn(min = 104.dp).pressScale(interaction).glass()
            .clickable(interaction, ripple(), role = Role.Button, onClickLabel = "Open $label", onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconChip(icon, tint, size = 28.dp)
            HGap(7.dp)
            Caption(label, Modifier.weight(1f), color = if (neutral) Palette.muted else tint, size = 10.sp)
            Icon(Icons.Outlined.NorthEast, null, tint = Palette.faint, modifier = Modifier.size(14.dp))
        }
        Column {
            Text(value, color = Palette.text, fontFamily = Fonts.display, fontSize = 20.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, style = tabular())
            if (sub != null) Text(sub, color = if (neutral) Palette.muted else tint, fontSize = 13.sp, lineHeight = 17.sp)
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
        IconChip(icon, tint, size = 32.dp, pending = pending)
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

/** A prominent action with a contrasting label. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Palette.cyan, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.fillMaxWidth().heightIn(min = 52.dp).alpha(if (enabled) 1f else 0.4f).pressScale(interaction).clip(ButtonShape).background(color)
            .clickable(interaction, ripple(color = Palette.ink), enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Palette.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
}

/** Full-width outlined button for the second choice. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.fillMaxWidth().heightIn(min = 50.dp).pressScale(interaction).clip(ButtonShape).border(1.dp, Palette.outline, ButtonShape)
            .clickable(interaction, ripple(), role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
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
            PrimaryButton(confirmLabel, onClick = { onDismiss(); onConfirm() }, color = if (tint == Palette.red) Palette.red else Palette.cyan)
            SecondaryButton("Cancel", onClick = onDismiss)
        }
    }
}

/** A choice chip with a filled selected state. */
@Composable
fun WChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier) =
    FilterChip(
        selected = selected, onClick = onClick, label = label, modifier = modifier,
        shape = ChipShape,
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = selected,
            borderColor = Palette.outline, selectedBorderColor = Palette.cyan,
            borderWidth = 1.dp, selectedBorderWidth = 1.dp,
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent, labelColor = Palette.text,
            selectedContainerColor = Palette.cyan, selectedLabelColor = Palette.ink,
        ),
    )
