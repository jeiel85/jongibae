package com.jeiel85.jongibae.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.jongibae.core.Pond
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** The light a pond lies in. */
class Water(val name: String, ground: Long, pond: Long, ink: Long) { val ground = Color(ground); val pond = Color(pond); val ink = Color(ink) }
val WATERS = listOf(Water("아침 연못", 0xFFE3EFE6, 0xFFBFDDD9, 0xFF24423F), Water("한낮 연못", 0xFFEAF3F7, 0xFFA9D3E6, 0xFF1F3C4D), Water("노을 연못", 0xFFF7E7DA, 0xFFF2C6A8, 0xFF4D2F24), Water("달밤 연못", 0xFF131E2E, 0xFF23395A, 0xFFDDE7F5))
val Pond.water get() = WATERS[(number - 1) % WATERS.size]
/** The four ways a bow can point, as they are said. */
val SIDES = listOf("위", "오른", "아래", "왼")
/** The colour of a boat's sail tells its heading too, besides the bow itself. */
private val SAILS = listOf(0xFFE8735A, 0xFFE6A93C, 0xFF3F9E96, 0xFF8A72C9).map { Color(it) }

/** Where the cells of a pond lie in [area]; the same for the screen and the touches. */
class Reach(val pond: Pond, area: Rect, most: Float) {
    /** A split screen can leave no room at all; the cells are then small, never of no size. */
    val cell = minOf(area.width / (pond.wide + .8f), area.height / (pond.tall + .8f), most).coerceAtLeast(4f)
    val left = area.center.x - pond.wide * cell / 2
    val top = area.center.y - pond.tall * cell / 2
    /** The water itself, a little wider than its cells. */
    val shore = Rect(left - cell * .3f, top - cell * .3f, left + pond.wide * cell + cell * .3f, top + pond.tall * cell + cell * .3f)
    fun at(c: Int) = Offset(left + (c % pond.wide + .5f) * cell, top + (c / pond.wide + .5f) * cell)
    fun cellAt(p: Offset): Int? {
        val x = floor((p.x - left) / cell).toInt(); val y = floor((p.y - top) / cell).toInt()
        return if (x in 0 until pond.wide && y in 0 until pond.tall) y * pond.wide + x else null
    }
}

// A paper boat seen from above with its bow up, one cell high: drawn by moving, turning and sizing these, so that no frame makes them anew.
private val HULL = Path().apply { moveTo(0f, -.42f); lineTo(.26f, 0f); lineTo(.17f, .35f); lineTo(-.17f, .35f); lineTo(-.26f, 0f); close() }
private val SIDE = Path().apply { moveTo(0f, -.42f); lineTo(.26f, 0f); lineTo(.17f, .35f); lineTo(0f, .35f); close() }
private val SAIL = Path().apply { moveTo(0f, -.19f); lineTo(.115f, .15f); lineTo(-.115f, .15f); close() }

/** The boat with heading [kind] at [at] in a cell [s] wide, its bow turned [turn] degrees from straight up. */
fun DrawScope.boat(kind: Int, at: Offset, s: Float, turn: Float, alpha: Float = 1f, grown: Float = 1f) {
    if (s <= 0f || alpha <= 0f || grown <= 0f) return
    drawOval(Color.Black.copy(alpha = .13f * alpha), Offset(at.x - s * .27f * grown, at.y - s * .22f * grown + s * .07f), Size(s * .54f * grown, s * .56f * grown))
    withTransform({ translate(at.x, at.y); rotate(turn, Offset.Zero); scale(s * grown, s * grown, Offset.Zero) }) {
        drawPath(HULL, Color(0xFFFDFBF5).copy(alpha = alpha)); drawPath(SIDE, Color(0xFFE6E0D2).copy(alpha = alpha)); drawPath(SAIL, SAILS[kind % 4].copy(alpha = alpha))
        drawLine(Color(0xFFCFC8B8).copy(alpha = alpha), Offset(0f, -.42f), Offset(0f, -.19f), .02f)
    }
}

/** A lily pad in a cell [s] wide; as [bloom] grows from 0 a lotus opens on it. */
fun DrawScope.pad(at: Offset, s: Float, seed: Int, bloom: Float = 0f) {
    if (s <= 0f) return
    val r = s * .4f; val notch = seed * 67f % 360f
    drawCircle(Color.Black.copy(alpha = .12f), r, at + Offset(0f, s * .04f))
    drawArc(Color(0xFF5E9E6A), notch + 16f, 328f, true, at - Offset(r, r), Size(r * 2, r * 2))
    drawArc(Color(0xFF79B77F), notch + 16f, 328f, true, at - Offset(r * .8f, r * .8f), Size(r * 1.6f, r * 1.6f))
    for (k in 0 until 5) { val a = Math.toRadians((notch + 50.0 + k * 66)); drawLine(Color(0xFF5E9E6A).copy(alpha = .6f), at, at + Offset(cos(a).toFloat(), sin(a).toFloat()) * (r * .74f), s * .014f) }
    if (bloom > 0f) for (ring in 0..1) for (k in 0 until 7) {
        val a = Math.toRadians(k * 360.0 / 7 + ring * 26); val reach = r * (if (ring == 0) .62f else .36f) * bloom
        drawOval(if (ring == 0) Color(0xFFF4A7BC) else Color(0xFFFBD3DE), at + Offset(cos(a).toFloat(), sin(a).toFloat()) * reach - Offset(r * .2f, r * .2f) * bloom, Size(r * .4f, r * .4f) * bloom)
    }
    if (bloom > 0f) drawCircle(Color(0xFFF7DC6F), r * .14f * bloom, at)
}

/** Water that runs towards [dir]: three wedges that drift that way as [time] goes by. */
fun DrawScope.flow(at: Offset, s: Float, dir: Int, time: Float, ink: Color) {
    if (s <= 0f) return
    val along = Offset(Pond.DX[dir].toFloat(), Pond.DY[dir].toFloat()); val across = Offset(-along.y, along.x)
    drawCircle(ink.copy(alpha = .07f), s * .42f, at)
    for (k in 0 until 3) {
        val run = ((k + time * .7f) % 3f) / 3f               // 0..1 along the cell
        val mid = at + along * ((run - .5f) * s * .6f); val fade = sin(run * Math.PI).toFloat()
        val path = Path().apply { (mid - along * (s * .08f) + across * (s * .15f)).let { moveTo(it.x, it.y) }; (mid + along * (s * .08f)).let { lineTo(it.x, it.y) }; (mid - along * (s * .08f) - across * (s * .15f)).let { lineTo(it.x, it.y) } }
        drawPath(path, ink.copy(alpha = .5f * fade), style = Stroke(s * .05f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** The water of a pond with a few slow rings on it. */
fun DrawScope.water(reach: Reach, water: Water, time: Float) {
    val s = reach.shore; val corner = CornerRadius(reach.cell * .7f)
    drawRoundRect(lerp(water.pond, water.ink, .22f), s.topLeft + Offset(0f, reach.cell * .07f), s.size, corner)
    drawRoundRect(water.pond, s.topLeft, s.size, corner)
    drawRoundRect(Color.White.copy(alpha = .16f), s.topLeft, s.size, corner, style = Stroke(reach.cell * .06f))
    for (k in 0 until 5) {
        val age = ((time * .11f + k * .2f) % 1f)
        val mid = Offset(s.left + s.width * (.18f + (k * .37f) % .64f), s.top + s.height * (.15f + (k * .53f) % .7f))
        drawCircle(Color.White.copy(alpha = .22f * (1 - age)), reach.cell * (.2f + age * .9f), mid, style = Stroke(reach.cell * .025f))
    }
}

/** A pond as it lay at the start, as a picture for the album. */
fun portrait(pond: Pond, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val reach = Reach(pond, Rect(0f, 0f, side.toFloat(), side.toFloat()), side.toFloat())
        water(reach, pond.water, 3f)
        for (c in 0 until pond.cells) {
            if (pond.pads[c]) pad(reach.at(c), reach.cell, c, 1f)
            if (pond.flows[c] >= 0) flow(reach.at(c), reach.cell, pond.flows[c], 0f, pond.water.ink)
            if (pond.boats[c] >= 0) boat(pond.boats[c], reach.at(c), reach.cell, pond.boats[c] * 90f)
        }
    }
}
