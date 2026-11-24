package com.anandu.windsor.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Icons drawn for this app where Material has nothing that looks like the function: the boot,
 * the windows, seat ventilation, a tyre and the 12V battery. All are 24 × 24 line icons with
 * round ends, so they sit beside Material's Rounded set.
 */
object WIcons {
    private fun line(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { d ->
                addPath(
                    addPathNodes(d), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private const val WHEEL_FRONT = "M4.5 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0"
    private const val WHEEL_REAR = "M13.5 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0"

    /** A hatchback from the side with its tailgate lifted. */
    val Boot: ImageVector by lazy {
        line(
            "Boot",
            "M4.5 17H2.5V14L4.5 13L7.5 8.5H14.5", // nose, windscreen, roof up to the hinge
            "M8.5 17H13.5", // sill between the wheels
            "M17.5 17H20V12.5", // rear bumper
            "M14.5 8.5L21 4.5", // the open tailgate
            WHEEL_FRONT, WHEEL_REAR,
        )
    }

    private const val GLASS = "M4 20.5V11.5L8.5 4H17.5a2 2 0 0 1 2 2V20.5Z"
    private const val SILL = "M4 11.5H19.5"

    /** A door window with an arrow going down: open the windows. */
    val WindowDown: ImageVector by lazy { line("WindowDown", GLASS, SILL, "M12 13.8V18.2", "M9.8 16.2L12 18.4L14.2 16.2") }

    /** A door window with an arrow going up: close the windows. */
    val WindowUp: ImageVector by lazy { line("WindowUp", GLASS, SILL, "M12 18.4V14", "M9.8 16L12 13.8L14.2 16") }

    /** A seat from the side with air rising off it. */
    val SeatVent: ImageVector by lazy {
        line(
            "SeatVent",
            "M6 4L8 15H16.5", // backrest and cushion
            "M10 15V19.5", "M7 19.5H17", // base
            "M12.5 4.5q1.5 1.5 0 3q-1.5 1.5 0 3", // air
            "M16.5 4.5q1.5 1.5 0 3q-1.5 1.5 0 3",
        )
    }

    /** A wheel: tyre, rim and four spokes. */
    val Tyre: ImageVector by lazy {
        line(
            "Tyre",
            "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0",
            "M8.5 12a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0",
            "M12 3V8.5", "M12 15.5V21", "M3 12H8.5", "M15.5 12H21",
        )
    }

    /** A car battery: box, two terminals, plus and minus. */
    val CarBattery: ImageVector by lazy {
        line(
            "CarBattery",
            "M3 8.5H21V19H3Z",
            "M6 8.5V6H9V8.5", "M15 8.5V6H18V8.5",
            "M5.5 13.75H8.5", "M15.5 13.75H18.5", "M17 12.25V15.25",
        )
    }
}
