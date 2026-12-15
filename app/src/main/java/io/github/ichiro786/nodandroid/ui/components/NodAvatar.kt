package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

enum class NodState { Idle, Thinking, Working, NeedsYou, Done, Asleep }

private val BodyPink = Color(0xFFFF91AC)
private val FaceInk = Color(0xFF3B0A1E)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NodAvatar(state: NodState, modifier: Modifier = Modifier) {
    val label = when (state) {
        NodState.Idle -> "idle"
        NodState.Thinking -> "thinking"
        NodState.Working -> "working"
        NodState.NeedsYou -> "needs you"
        NodState.Done -> "done"
        NodState.Asleep -> "asleep"
    }
    val body = MaterialShapes.Cookie9Sided.toPath()
    Canvas(modifier.size(50.dp).semantics { contentDescription = "Nod, $label" }) {
        drawIdle(body)
    }
}

private fun DrawScope.drawIdle(body: Path) {
    val side = size.minDimension
    val bounds = body.getBounds()
    val factor = side / maxOf(bounds.width, bounds.height)
    withTransform({
        translate(center.x - bounds.center.x * factor, center.y - bounds.center.y * factor)
        scale(factor, factor, pivot = Offset.Zero)
    }) {
        drawPath(body, BodyPink)
    }

    val origin = center - Offset(side / 2, side / 2)
    fun point(x: Float, y: Float) = origin + Offset(x * side, y * side)

    val eye = Size(side * 0.09f, side * 0.14f)
    drawOval(FaceInk, topLeft = point(0.31f, 0.36f), size = eye)
    drawOval(FaceInk, topLeft = point(0.60f, 0.36f), size = eye)

    val left = point(0.35f, 0.57f)
    val controlLeft = point(0.41f, 0.72f)
    val controlRight = point(0.59f, 0.72f)
    val right = point(0.65f, 0.57f)
    val smile = Path().apply {
        moveTo(left.x, left.y)
        cubicTo(controlLeft.x, controlLeft.y, controlRight.x, controlRight.y, right.x, right.y)
    }
    drawPath(smile, FaceInk, style = Stroke(width = side * 0.04f, cap = StrokeCap.Round))
}
