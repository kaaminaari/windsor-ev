package com.anandu.windsor.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.plan.RouteOption
import com.anandu.windsor.store.Reading
import kotlin.math.*

/** The same engraved scale reads clockwise on the battery instrument and cabin selector. */
@Composable
internal fun RelayDial(fraction: Float?, value: String, label: String, modifier: Modifier = Modifier, accent: Color = Palette.cyan) {
    val level by animateFloatAsState(fraction?.coerceIn(0f, 1f) ?: 0f,
        if (reducedMotion()) snap() else tween(300), label = "instrument level")
    Box(modifier.aspectRatio(1f).semantics(mergeDescendants = true) {}, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2 - 3.dp.toPx()
            for (i in 0..36) {
                val a = Math.toRadians(137.0 + 266.0 * i / 36)
                val unit = Offset(cos(a).toFloat(), sin(a).toFloat())
                val mark = if (i % 3 == 0) 10.dp.toPx() else 6.dp.toPx()
                val filled = fraction != null && level > 0 && i / 36f <= level
                drawLine(if (filled) accent else Palette.outline.copy(alpha = .52f),
                    center + unit * (radius - mark), center + unit * radius, 2.dp.toPx(), StrokeCap.Round)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = Palette.text, fontFamily = Fonts.body, fontWeight = FontWeight.SemiBold,
                fontSize = if (LocalDensity.current.fontScale > 1.35f) 26.sp else 39.sp, style = tabular())
            Text(label, color = Palette.muted, fontFamily = Fonts.mono, fontSize = 11.sp)
        }
    }
}

@Composable
internal fun RelayCluster(r: Reading, image: String?, recentRange: Double?) {
    GlassCard(padding = 16.dp) {
        val (label, tone) = vehicleStatus(r)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Caption("Drive battery")
            StatusChip(label, tone)
        }
        Gap(12.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RelayDial(r.socPct?.toFloat()?.div(100), r.socPct?.let { "${it.roundToInt()}%" } ?: "—", "Charge",
                Modifier.weight(.43f), if ((r.socPct ?: 100.0) < 20) Palette.red else Palette.cyan)
            CarPicture(image, Modifier.weight(.57f).height(126.dp))
        }
        Gap(10.dp)
        HorizontalDivider(color = Palette.hairline)
        Gap(12.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Vehicle range", Fmt.km(r.rangeKm), Modifier.weight(1f))
            Stat("Recent driving", Fmt.km(recentRange), Modifier.weight(1f))
        }
    }
}

/** North-up route trace drawn only from the selected provider's returned geometry. */
@Composable
internal fun AtlasTrace(option: RouteOption, destination: String) {
    val route = option.route
    val points = remember(route) {
        val valid = route.path.filter { it.lat.isFinite() && it.lng.isFinite() }
        val stride = max(1, (valid.size + 599) / 600)
        val scale = cos(Math.toRadians(valid.firstOrNull()?.lat ?: 0.0)).coerceAtLeast(.01)
        val origin = valid.firstOrNull()
        valid.filterIndexed { i, _ -> i % stride == 0 || i == valid.lastIndex }.map {
            Offset((((it.lng - (origin?.lng ?: 0.0) + 540.0) % 360.0 - 180.0) * scale).toFloat(), ((origin?.lat ?: 0.0) - it.lat).toFloat())
        }
    }
    if (points.size < 2) return
    val ink = Color(0xFF12346C)
    val cobalt = Color(0xFF245BD4)
    val reveal = remember(route) { androidx.compose.animation.core.Animatable(0f) }
    val reduced = reducedMotion()
    androidx.compose.runtime.LaunchedEffect(route, reduced) { if (reduced) reveal.snapTo(1f) else reveal.animateTo(1f, tween(480)) }
    Column(Modifier.fillMaxWidth().clip(CardShape).background(Color(0xFFE0ECFA)).padding(16.dp)) {
        Text("Route overview", fontFamily = Fonts.mono, color = ink, fontSize = 12.sp)
        Text(destination, color = ink, fontFamily = Fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 22.sp)
        Canvas(Modifier.fillMaxWidth().height(148.dp).semantics { contentDescription = "Route outline to $destination" }) {
            val spacing = 24.dp.toPx()
            var x = spacing
            while (x < size.width) { drawLine(ink.copy(alpha=.09f), Offset(x,0f),Offset(x,size.height)); x += spacing }
            var y = spacing
            while (y < size.height) { drawLine(ink.copy(alpha=.09f), Offset(0f,y),Offset(size.width,y)); y += spacing }
            val minX = points.minOf { it.x }; val maxX = points.maxOf { it.x }
            val minY = points.minOf { it.y }; val maxY = points.maxOf { it.y }
            val pad = 14.dp.toPx()
            val factor = min((size.width-2*pad)/(maxX-minX).coerceAtLeast(.000001f), (size.height-2*pad)/(maxY-minY).coerceAtLeast(.000001f))
            fun screen(p: Offset) = center + (p - Offset((minX+maxX)/2,(minY+maxY)/2))*factor
            val path = Path()
            points.forEachIndexed { i,p -> val at = screen(p); if(i==0) path.moveTo(at.x,at.y) else path.lineTo(at.x,at.y) }
            val measure=PathMeasure().apply { setPath(path,false) }
            val drawn=Path()
            measure.getSegment(0f,measure.length*reveal.value,drawn,true)
            drawPath(path, cobalt.copy(alpha=.16f),style=Stroke(3.dp.toPx()))
            drawPath(drawn,cobalt,style=Stroke(3.dp.toPx(),cap=StrokeCap.Round))
            drawCircle(cobalt,5.dp.toPx(),screen(points.first()))
            drawCircle(Color.White,5.dp.toPx(),screen(points.last()))
            drawCircle(ink,5.dp.toPx(),screen(points.last()),style=Stroke(2.dp.toPx()))
        }
        Text(listOf(Fmt.km(route.distanceM/1000), Fmt.duration((route.durationS/60).toLong())).joinToString("  ·  "),
            color=ink,fontFamily=Fonts.mono,fontSize=13.sp)
    }
}
