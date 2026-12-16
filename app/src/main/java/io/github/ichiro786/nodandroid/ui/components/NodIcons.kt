package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Nod's outline icons: one 24-unit grid, a 1.9 stroke with round caps and joins, the same as the pill nav's tab
 * icons. Drawn here rather than pulled from material-icons-extended, so the app adds no dependency. Icon tints the
 * black stroke, so these take any colour like the Material icons they replace.
 */
internal object NodIcons {
    val Model by lazy { outline("Model") { sparkle() } }
    val Apps by lazy {
        outline("Apps") {
            roundRect(4f, 4f, 10.5f, 10.5f, 2f); roundRect(13.5f, 4f, 20f, 10.5f, 2f)
            roundRect(4f, 13.5f, 10.5f, 20f, 2f); roundRect(13.5f, 13.5f, 20f, 20f, 2f)
        }
    }
    val Wallet by lazy {
        outline("Spending") {
            roundRect(3f, 6.5f, 21f, 19.5f, 3f)
            roundRect(14.5f, 10.5f, 21f, 15.5f, 2f)
            moveTo(6f, 6.5f); lineTo(15.5f, 3.5f); lineTo(16.5f, 6.5f)
            dot(17.75f, 13f)
        }
    }
    val Rules by lazy {
        outline("Approval rules") {
            moveTo(4f, 7f); lineTo(5.6f, 8.6f); lineTo(8.5f, 5.6f)
            moveTo(11.5f, 7.2f); lineTo(20f, 7.2f)
            moveTo(4f, 15.5f); lineTo(5.6f, 17.1f); lineTo(8.5f, 14.1f)
            moveTo(11.5f, 15.7f); lineTo(20f, 15.7f)
        }
    }
    val Memory by lazy {
        outline("Memory") {
            moveTo(6.5f, 3.5f); lineTo(17.5f, 3.5f); lineTo(17.5f, 20.5f); lineTo(12f, 16.5f); lineTo(6.5f, 20.5f); close()
        }
    }
    val Lock by lazy {
        outline("Lock") {
            roundRect(5f, 10.5f, 19f, 20.5f, 2.5f)
            moveTo(8f, 10.5f); lineTo(8f, 7.5f)
            curveTo(8f, 5.3f, 9.8f, 3.5f, 12f, 3.5f); curveTo(14.2f, 3.5f, 16f, 5.3f, 16f, 7.5f)
            lineTo(16f, 10.5f)
            moveTo(12f, 14.5f); lineTo(12f, 16.5f)
        }
    }
    val Key by lazy {
        outline("Login") {
            circle(8f, 15.5f, 4.5f)
            moveTo(11.2f, 12.3f); lineTo(20f, 3.5f)
            moveTo(15.5f, 8f); lineTo(18f, 10.5f)
            moveTo(18f, 5.5f); lineTo(20.5f, 8f)
        }
    }
    val Card by lazy {
        outline("Card") {
            roundRect(3f, 5.5f, 21f, 18.5f, 2.5f)
            moveTo(3f, 10f); lineTo(21f, 10f)
            moveTo(7f, 14.5f); lineTo(10f, 14.5f)
        }
    }
    val Bell by lazy {
        outline("Notifications") {
            moveTo(6f, 16.5f); lineTo(6f, 11f)
            curveTo(6f, 7.7f, 8.7f, 5f, 12f, 5f); curveTo(15.3f, 5f, 18f, 7.7f, 18f, 11f)
            lineTo(18f, 16.5f); lineTo(19.5f, 18f); lineTo(4.5f, 18f); close()
            moveTo(10f, 20.5f); curveTo(10.8f, 21.3f, 13.2f, 21.3f, 14f, 20.5f)
            moveTo(12f, 3f); lineTo(12f, 5f)
        }
    }
    val Moon by lazy {
        outline("Quiet hours") {
            moveTo(20f, 14.5f)
            curveTo(19f, 18.3f, 15.6f, 21f, 11.6f, 21f); curveTo(6.8f, 21f, 3f, 17.2f, 3f, 12.4f)
            curveTo(3f, 8.4f, 5.7f, 5f, 9.5f, 4f); curveTo(9f, 5.1f, 8.7f, 6.3f, 8.7f, 7.6f)
            curveTo(8.7f, 12.2f, 12.4f, 15.9f, 17f, 15.9f); curveTo(18.1f, 15.9f, 19.1f, 15.4f, 20f, 14.5f); close()
        }
    }
    val Palette by lazy {
        outline("Dynamic color") {
            moveTo(12f, 3f)
            curveTo(7f, 3f, 3f, 7f, 3f, 12f); curveTo(3f, 17f, 7f, 21f, 12f, 21f)
            curveTo(13.1f, 21f, 13.8f, 20.2f, 13.8f, 19.2f); curveTo(13.8f, 18.7f, 13.6f, 18.3f, 13.3f, 17.9f)
            curveTo(13f, 17.6f, 12.8f, 17.1f, 12.8f, 16.7f); curveTo(12.8f, 15.7f, 13.6f, 14.9f, 14.6f, 14.9f)
            lineTo(16.8f, 14.9f)
            curveTo(19.1f, 14.9f, 21f, 13f, 21f, 10.7f); curveTo(21f, 6.4f, 17f, 3f, 12f, 3f); close()
            dot(7.5f, 11.5f); dot(9.8f, 7.6f); dot(14.2f, 7.6f); dot(16.8f, 10.8f)
        }
    }
    val Contrast by lazy {
        outline("Theme", fill = {
            moveTo(12f, 3f); arcTo(9f, 9f, 0f, false, true, 12f, 21f); close()
        }) { circle(12f, 12f, 9f) }
    }
    val Phone by lazy {
        outline("Phone") {
            roundRect(6.5f, 3f, 17.5f, 21f, 2.5f)
            moveTo(10.5f, 18f); lineTo(13.5f, 18f)
        }
    }
    val Mic by lazy {
        outline("Voice") {
            roundRect(9f, 3f, 15f, 14f, 3f)
            moveTo(5.5f, 11f); curveTo(5.5f, 14.6f, 8.4f, 17.5f, 12f, 17.5f); curveTo(15.6f, 17.5f, 18.5f, 14.6f, 18.5f, 11f)
            moveTo(12f, 17.5f); lineTo(12f, 21f)
            moveTo(9f, 21f); lineTo(15f, 21f)
        }
    }
    val Speaker by lazy {
        outline("Spoken replies") {
            moveTo(4f, 9.5f); lineTo(7.5f, 9.5f); lineTo(12f, 5.5f); lineTo(12f, 18.5f); lineTo(7.5f, 14.5f); lineTo(4f, 14.5f); close()
            moveTo(15.5f, 9f); curveTo(16.4f, 9.8f, 16.9f, 10.9f, 16.9f, 12f); curveTo(16.9f, 13.1f, 16.4f, 14.2f, 15.5f, 15f)
            moveTo(18.2f, 6.5f); curveTo(19.7f, 8f, 20.5f, 9.9f, 20.5f, 12f); curveTo(20.5f, 14.1f, 19.7f, 16f, 18.2f, 17.5f)
        }
    }
    val Waveform by lazy {
        outline("Saved voice") {
            moveTo(4f, 10f); lineTo(4f, 14f)
            moveTo(8f, 7f); lineTo(8f, 17f)
            moveTo(12f, 4f); lineTo(12f, 20f)
            moveTo(16f, 7f); lineTo(16f, 17f)
            moveTo(20f, 10f); lineTo(20f, 14f)
        }
    }
    val Bolt by lazy {
        outline("Skills") {
            moveTo(13f, 3f); lineTo(5f, 13.5f); lineTo(11.5f, 13.5f); lineTo(10.5f, 21f); lineTo(19f, 10f); lineTo(12.5f, 10f); close()
        }
    }
    val Monitor by lazy {
        outline("Computer") {
            roundRect(3f, 4f, 21f, 16f, 2.5f)
            moveTo(12f, 16f); lineTo(12f, 20f)
            moveTo(8.5f, 20f); lineTo(15.5f, 20f)
        }
    }
    val Server by lazy {
        outline("Server") {
            roundRect(4f, 4f, 20f, 10.5f, 2.5f)
            roundRect(4f, 13.5f, 20f, 20f, 2.5f)
            dot(7.75f, 7.25f); dot(7.75f, 16.75f)
        }
    }
    val Exit by lazy {
        outline("Disconnect", autoMirror = true) {
            moveTo(14f, 4f); lineTo(6.5f, 4f); curveTo(5.1f, 4f, 4f, 5.1f, 4f, 6.5f)
            lineTo(4f, 17.5f); curveTo(4f, 18.9f, 5.1f, 20f, 6.5f, 20f); lineTo(14f, 20f)
            moveTo(10f, 12f); lineTo(20.5f, 12f)
            moveTo(17f, 8.5f); lineTo(20.5f, 12f); lineTo(17f, 15.5f)
        }
    }
    val Feedback by lazy {
        outline("Feedback") {
            moveTo(5.5f, 4f); lineTo(18.5f, 4f); curveTo(19.9f, 4f, 21f, 5.1f, 21f, 6.5f)
            lineTo(21f, 14.5f); curveTo(21f, 15.9f, 19.9f, 17f, 18.5f, 17f)
            lineTo(10f, 17f); lineTo(6f, 20.5f); lineTo(6f, 17f); lineTo(5.5f, 17f)
            curveTo(4.1f, 17f, 3f, 15.9f, 3f, 14.5f); lineTo(3f, 6.5f); curveTo(3f, 5.1f, 4.1f, 4f, 5.5f, 4f); close()
            moveTo(12f, 7.5f); lineTo(12f, 10.8f)
            dot(12f, 13.6f)
        }
    }
    val Globe by lazy {
        outline("Time zone") {
            circle(12f, 12f, 9f)
            moveTo(3f, 12f); lineTo(21f, 12f)
            moveTo(12f, 3f)
            curveTo(14.5f, 5.5f, 15.7f, 8.7f, 15.7f, 12f); curveTo(15.7f, 15.3f, 14.5f, 18.5f, 12f, 21f)
            curveTo(9.5f, 18.5f, 8.3f, 15.3f, 8.3f, 12f); curveTo(8.3f, 8.7f, 9.5f, 5.5f, 12f, 3f); close()
        }
    }
    val Flag by lazy {
        outline("Region") {
            moveTo(5f, 21f); lineTo(5f, 4.5f)
            curveTo(9f, 2.5f, 11f, 6.5f, 15f, 4.5f); curveTo(16.5f, 3.8f, 18f, 3.8f, 19f, 4f)
            lineTo(19f, 13f); curveTo(18f, 12.8f, 16.5f, 12.8f, 15f, 13.5f); curveTo(11f, 15.5f, 9f, 11.5f, 5f, 13.5f)
        }
    }
    val Clock by lazy {
        outline("Clock") {
            circle(12f, 12f, 9f)
            moveTo(12f, 7f); lineTo(12f, 12f); lineTo(15.5f, 14f)
        }
    }
    val Pencil by lazy {
        outline("Instructions") {
            moveTo(4f, 20f); lineTo(4.8f, 16.2f); lineTo(15.5f, 5.5f)
            curveTo(16.3f, 4.7f, 17.7f, 4.7f, 18.5f, 5.5f); curveTo(19.3f, 6.3f, 19.3f, 7.7f, 18.5f, 8.5f)
            lineTo(7.8f, 19.2f); close()
            moveTo(13.5f, 7.5f); lineTo(16.5f, 10.5f)
        }
    }
    val Document by lazy {
        outline("Document") {
            moveTo(14f, 3f); lineTo(6.5f, 3f); curveTo(5.7f, 3f, 5f, 3.7f, 5f, 4.5f)
            lineTo(5f, 19.5f); curveTo(5f, 20.3f, 5.7f, 21f, 6.5f, 21f); lineTo(17.5f, 21f)
            curveTo(18.3f, 21f, 19f, 20.3f, 19f, 19.5f); lineTo(19f, 8f); close()
            moveTo(14f, 3f); lineTo(14f, 8f); lineTo(19f, 8f)
            moveTo(8.5f, 13f); lineTo(15.5f, 13f)
            moveTo(8.5f, 16.5f); lineTo(13f, 16.5f)
        }
    }
    val Receipt by lazy {
        outline("Statement") {
            moveTo(6f, 3f); lineTo(18f, 3f); lineTo(18f, 21f); lineTo(15f, 19.5f); lineTo(12f, 21f)
            lineTo(9f, 19.5f); lineTo(6f, 21f); close()
            moveTo(9f, 8f); lineTo(15f, 8f)
            moveTo(9f, 12f); lineTo(15f, 12f)
        }
    }
    val Trash by lazy {
        outline("Delete") {
            moveTo(4f, 6.5f); lineTo(20f, 6.5f)
            moveTo(9f, 6.5f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 6.5f)
            moveTo(6f, 6.5f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 6.5f)
            moveTo(10f, 10.5f); lineTo(10f, 16f)
            moveTo(14f, 10.5f); lineTo(14f, 16f)
        }
    }
    val Sliders by lazy {
        outline("Settings") {
            moveTo(4f, 7f); lineTo(6.8f, 7f); moveTo(11.2f, 7f); lineTo(20f, 7f); circle(9f, 7f, 2.2f)
            moveTo(4f, 17f); lineTo(12.8f, 17f); moveTo(17.2f, 17f); lineTo(20f, 17f); circle(15f, 17f, 2.2f)
        }
    }
    val Search by lazy {
        outline("Search") {
            circle(10.5f, 10.5f, 6.5f)
            moveTo(15.3f, 15.3f); lineTo(20f, 20f)
        }
    }
    val Chart by lazy {
        outline("Usage") {
            moveTo(4f, 20f); lineTo(20f, 20f)
            moveTo(7f, 16.5f); lineTo(7f, 12f)
            moveTo(12f, 16.5f); lineTo(12f, 6f)
            moveTo(17f, 16.5f); lineTo(17f, 9.5f)
        }
    }
    val Plug by lazy {
        outline("Connection") {
            moveTo(9f, 3.5f); lineTo(9f, 7.5f)
            moveTo(15f, 3.5f); lineTo(15f, 7.5f)
            moveTo(6.5f, 7.5f); lineTo(17.5f, 7.5f); lineTo(17.5f, 11f)
            curveTo(17.5f, 14f, 15f, 16.5f, 12f, 16.5f); curveTo(9f, 16.5f, 6.5f, 14f, 6.5f, 11f); close()
            moveTo(12f, 16.5f); lineTo(12f, 20.5f)
        }
    }
    val Stop by lazy { outline("Stop") { roundRect(6.5f, 6.5f, 17.5f, 17.5f, 2.5f) } }
    val Sun by lazy {
        outline("Daily brief") {
            circle(12f, 12f, 4f)
            moveTo(12f, 2.5f); lineTo(12f, 4.5f); moveTo(12f, 19.5f); lineTo(12f, 21.5f)
            moveTo(2.5f, 12f); lineTo(4.5f, 12f); moveTo(19.5f, 12f); lineTo(21.5f, 12f)
            moveTo(5.3f, 5.3f); lineTo(6.7f, 6.7f); moveTo(17.3f, 17.3f); lineTo(18.7f, 18.7f)
            moveTo(5.3f, 18.7f); lineTo(6.7f, 17.3f); moveTo(17.3f, 6.7f); lineTo(18.7f, 5.3f)
        }
    }
    val Eye by lazy {
        outline("Watch") {
            moveTo(2.5f, 12f)
            curveTo(4.8f, 7.6f, 8.1f, 5.5f, 12f, 5.5f); curveTo(15.9f, 5.5f, 19.2f, 7.6f, 21.5f, 12f)
            curveTo(19.2f, 16.4f, 15.9f, 18.5f, 12f, 18.5f); curveTo(8.1f, 18.5f, 4.8f, 16.4f, 2.5f, 12f); close()
            circle(12f, 12f, 3f)
        }
    }
    val Bulb by lazy {
        outline("Ideas") {
            moveTo(9f, 17.5f); curveTo(9f, 15.5f, 6f, 14f, 6f, 10f)
            curveTo(6f, 6.7f, 8.7f, 4f, 12f, 4f); curveTo(15.3f, 4f, 18f, 6.7f, 18f, 10f)
            curveTo(18f, 14f, 15f, 15.5f, 15f, 17.5f); close()
            moveTo(10f, 20.5f); lineTo(14f, 20.5f)
        }
    }
    /** The pill nav's Chat glyph, for places that mean "ask Nod". */
    val Chat by lazy {
        outline("Chat") {
            moveTo(4f, 17f); curveTo(0f, 10f, 6f, 4f, 12f, 4f); curveTo(18f, 4f, 21f, 8f, 21f, 12f)
            curveTo(21f, 18f, 15f, 21f, 8f, 19f); lineTo(3f, 20f); close()
        }
    }
    val Check by lazy { outline("Check") { moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7f) } }
    /** Why a notice is shown: a computer, an alert or an info mark. */
    val Alert by lazy {
        outline("Alert") {
            circle(12f, 12f, 9f)
            moveTo(12f, 7.5f); lineTo(12f, 12.5f)
            dot(12f, 16f)
        }
    }
}

private fun outline(
    name: String, autoMirror: Boolean = false, fill: (PathBuilder.() -> Unit)? = null, block: PathBuilder.() -> Unit,
): ImageVector = ImageVector.Builder(
    name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    autoMirror = autoMirror,
).apply {
    fill?.let { shape -> path(fill = SolidColor(Color.Black), pathBuilder = shape) }
    path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round, pathBuilder = block)
}.build()

private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, false, true, cx + r, cy)
    arcTo(r, r, 0f, false, true, cx - r, cy)
    close()
}

private fun PathBuilder.roundRect(left: Float, top: Float, right: Float, bottom: Float, radius: Float) {
    moveTo(left + radius, top)
    lineTo(right - radius, top)
    arcTo(radius, radius, 0f, false, true, right, top + radius)
    lineTo(right, bottom - radius)
    arcTo(radius, radius, 0f, false, true, right - radius, bottom)
    lineTo(left + radius, bottom)
    arcTo(radius, radius, 0f, false, true, left, bottom - radius)
    lineTo(left, top + radius)
    arcTo(radius, radius, 0f, false, true, left + radius, top)
    close()
}

/** A round dot: a zero-length stroke drawn with round caps. */
private fun PathBuilder.dot(x: Float, y: Float) {
    moveTo(x, y)
    lineTo(x + .01f, y)
}

private fun PathBuilder.sparkle() {
    moveTo(12f, 3f)
    curveTo(12.8f, 8.2f, 15.8f, 11.2f, 21f, 12f)
    curveTo(15.8f, 12.8f, 12.8f, 15.8f, 12f, 21f)
    curveTo(11.2f, 15.8f, 8.2f, 12.8f, 3f, 12f)
    curveTo(8.2f, 11.2f, 11.2f, 8.2f, 12f, 3f)
    close()
}
