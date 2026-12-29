package io.github.khoryz666.pocket.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.roundToInt

// What the app is made of: denim pockets, bright thread, and a rivet to press.

private const val STITCH = 7f
private const val GAP = 6f

/** A dashed line that looks sewn. Lengths are in dp. */
fun DrawScope.thread(width: Dp = 2.dp) = Stroke(
    width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round,
    pathEffect = PathEffect.dashPathEffect(floatArrayOf(STITCH.dp.toPx(), GAP.dp.toPx())),
)

/** Sews from [from] to [to], as a share of the width, at half height. */
fun DrawScope.sew(colour: Color, from: Float = 0f, to: Float = 1f, width: Dp = 2.dp) {
    if (to <= from) return
    // Whole stitches of one long thread, so they stay where they are while it grows.
    val step = (STITCH + GAP).dp.toPx()
    val stitch = STITCH.dp.toPx()
    val y = size.height / 2
    var x = width.toPx() / 2
    while (x < size.width) {
        val a = maxOf(x, from * size.width)
        val b = minOf(x + stitch, to * size.width, size.width - width.toPx() / 2)
        if (b > a) drawLine(colour, Offset(a, y), Offset(b, y), width.toPx(), StrokeCap.Round)
        x += step
    }
}

/** A sewn line under the content. */
fun Modifier.stitchedUnder(colour: Color) = drawBehind {
    val line = Path().apply { moveTo(1.dp.toPx(), size.height); lineTo(size.width - 1.dp.toPx(), size.height) }
    drawPath(line, colour, style = thread())
}

/** Lies [by] over what comes before it in a column. */
fun Modifier.overlap(by: Dp) = layout { measurable, constraints ->
    val it = measurable.measure(constraints)
    layout(it.width, it.height - by.roundToPx()) { it.place(0, -by.roundToPx()) }
}

/** The mouth of a pocket that fills the screen's width: it sags a little, with two seams along it. */
fun Modifier.pocketFront(cloth: Color, thread: Color) = drawBehind {
    val sag = 12.dp.toPx()
    fun mouth(y: Float) = Path().apply { moveTo(0f, y); quadraticTo(size.width / 2, y + sag * 2, size.width, y) }
    drawPath(mouth(0f).apply { lineTo(size.width, size.height); lineTo(0f, size.height); close() }, cloth)
    drawPath(mouth(7.dp.toPx()), thread, style = thread())
    drawPath(mouth(12.dp.toPx()), thread, style = thread())
}

/** A whole back pocket, pointed at the bottom. */
fun Modifier.backPocket(cloth: Color, thread: Color) = drawBehind {
    val round = 10.dp.toPx()
    fun shape(inset: Float, top: Float) = Path().apply {
        val sag = 10.dp.toPx()
        val point = 22.dp.toPx()
        moveTo(inset, top)
        quadraticTo(size.width / 2, top + sag * 2, size.width - inset, top)
        lineTo(size.width - inset, size.height - point - inset)
        lineTo(size.width / 2, size.height - inset)
        lineTo(inset, size.height - point - inset)
        close()
    }
    // The stroke rounds the corners.
    val cloak = shape(round / 2, round / 2)
    drawPath(cloak, cloth, style = Fill)
    drawPath(cloak, cloth, style = Stroke(round, join = StrokeJoin.Round))
    drawPath(shape(9.dp.toPx(), 11.dp.toPx()), thread, style = thread())
}

/** A record, embroidered. It turns while the music plays. */
@Composable
fun Record(playing: Boolean, modifier: Modifier) {
    val cloth = Cloth
    val thread = Thread
    val quiet = MaterialTheme.colorScheme.outlineVariant
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos {
            angle = (angle + (it - last) / 1e9f * TURN) % 360f
            last = it
        }
    }
    Canvas(modifier) {
        val r = size.minDimension / 2 - 2.dp.toPx()
        rotate(angle) {
            // The rings get lighter outwards. Each is a whole number of stitches, so the thread has no seam.
            for ((share, colour) in listOf(1f to quiet, 0.86f to quiet, 0.72f to quiet, 0.58f to cloth, 0.46f to cloth)) {
                val stitches = (2 * PI * r * share / (STITCH + GAP).dp.toPx()).roundToInt().coerceAtLeast(1)
                val step = 360f / stitches
                repeat(stitches) {
                    drawArc(
                        colour, it * step, step * STITCH / (STITCH + GAP), false, center - Offset(r * share, r * share),
                        Size(2 * r * share, 2 * r * share), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
            drawCircle(cloth, r * 0.36f)
            drawCircle(thread, r * 0.26f, style = thread())
            drawCircle(thread, r * 0.07f)
        }
    }
}

/** Degrees a second. */
private const val TURN = 24f

/** The rivet: press to play or pause. */
@Composable
fun Rivet(playing: Boolean, size: Dp, fill: Color, ink: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(fill).clickable(role = Role.Button, onClick = onClick).drawBehind {
            drawCircle(ink.copy(alpha = 0.25f), this.size.minDimension / 2 - 4.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        },
        contentAlignment = Alignment.Center,
    ) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(size * 0.58f), tint = ink) }
}
