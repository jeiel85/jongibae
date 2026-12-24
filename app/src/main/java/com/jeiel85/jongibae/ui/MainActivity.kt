package com.jeiel85.jongibae.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.jongibae.core.Sailing
import com.jeiel85.jongibae.core.Pond
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("pond", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val sailing = remember(number) { Sailing(Pond(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) WATERS[0] else sailing.pond.water
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (sailing.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(sailing, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("pond", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("떠나보내니 물이 다시 고요해요.", "부딪혀도 괜찮아요, 돌아오면 되니까요.", "앞이 트인 배부터 하나씩이에요.", "물살도 연잎도 길이 돼요.", "오늘도 한 연못, 잔잔해졌어요.")

private class Fly(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float)
/** A boat under way along [points]: one that leaves sails off the screen, one that is stopped goes as far as it can and comes back. */
private class Sail(val cell: Int, val kind: Int, val points: List<Offset>, val leaves: Boolean, val stopper: Int, val takes: Float, var done: Float = 0f) {
    val runs = points.zipWithNext { a, b -> (b - a).getDistance() }
    val long = runs.sum()
    /** Where the boat is after [way] of its course, and how its bow is turned there, in degrees from straight up. */
    fun place(way: Float): Pair<Offset, Float> {
        var rest = way.coerceIn(0f, long)
        for (i in runs.indices) {
            if (rest <= runs[i] || i == runs.lastIndex) { val d = points[i + 1] - points[i]; return (points[i] + d * (if (runs[i] > 0f) rest / runs[i] else 0f)) to Math.toDegrees(atan2(d.x.toDouble(), -d.y.toDouble())).toFloat() }
            rest -= runs[i]
        }
        return points.last() to 0f
    }
}

@Composable
private fun Play(sailing: Sailing, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val pond = sailing.pond; val water = pond.water
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(sailing.done) }
    // How far the lotuses have opened since the last boat left.
    var bloom by remember { mutableFloatStateOf(if (sailing.done) 1f else 0f) }
    val sails = remember { ArrayList<Sail>() }
    val flies = remember { ArrayList<Fly>() }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val wide = w > h; val bar = 60 * px
        val area = if (wide) Rect(0f, bar, w * .58f, h - bar) else Rect(0f, bar, w, h - minOf(210 * px, h * .3f))
        val reach = remember(w, h) { Reach(pond, area, 88 * px) }

        /** Sends the boat of [cell] on its way: off the pond when nothing stops it, else up to what stops it and back. */
        fun send(cell: Int) {
            if (finished || sails.any { it.cell == cell && !it.leaves }) return
            val course = sailing.tap(cell) ?: return
            val points = ArrayList<Offset>().apply { add(reach.at(cell)); course.cells.forEach { add(reach.at(it)) } }
            val on = Offset(Pond.DX[course.heading].toFloat(), Pond.DY[course.heading].toFloat())
            // A boat that leaves sails on until it is off the screen; one that is stopped noses up to what stops it.
            points += points.last() + on * (if (course.out) maxOf(w, h) else if (course.stopper >= 0) reach.cell * .3f else 0f)
            sails += Sail(cell, pond.boats[cell], points, course.out, course.stopper, if (course.out) .8f + .06f * course.cells.size else .34f + .05f * course.cells.size)
            version++; save(sailing.log)
            if (course.out) { sound.place(sailing.gone); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } else sound.tok(.16f)
            if (sailing.done) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
        }

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t; time += dt
                sails.removeAll { it.done += dt / it.takes; it.done >= 1f }
                if (finished && bloom < 1f) bloom = (bloom + dt / 1.4f).coerceAtMost(1f)
                flies.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && flies.size < 26 && Random.nextFloat() < dt * 5) flies += Fly(Offset(Random.nextFloat() * w, h * (.2f + Random.nextFloat() * .6f)), Offset((Random.nextFloat() - .5f) * 30 * px, -(8 + Random.nextFloat() * 22) * px), 1f, (1.6f + Random.nextFloat() * 2) * px, Random.nextFloat() * 6f)
            }
        }

        val told = when { version < 0 -> ""; finished -> "${pond.number}번째 연못의 종이배가 모두 떠났어요"; else -> "종이배 ${sailing.left}척이 남았어요" }
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = told }.pointerInput(w, h) {
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume(); var far = false
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: that is no tap.
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop || !change.pressed && change.isConsumed) far = true
                    change.consume()
                    if (!change.pressed) break
                }
                if (!far) reach.cellAt(down.position)?.let { send(it) }
            }
        }) {
            time; version
            val c = reach.cell
            water(reach, water, time)
            for (cell in 0 until pond.cells) {
                if (pond.flows[cell] >= 0) flow(reach.at(cell), c, pond.flows[cell], time, water.ink)
                if (pond.pads[cell]) {
                    // A lily pad that a boat has run into sways once.
                    val hit = sails.firstOrNull { !it.leaves && it.stopper == cell }
                    pad(reach.at(cell) + if (hit != null) Offset(sin(hit.done * 19f) * (1 - hit.done) * c * .04f, 0f) else Offset.Zero, c, cell, bloom)
                }
            }
            for (cell in 0 until pond.cells) {
                if (!sailing.there(cell) || sails.any { it.cell == cell }) continue
                // The boats ride the water a little, each in its own time; one that has been run into rocks.
                val hit = sails.firstOrNull { !it.leaves && it.stopper == cell }
                val rock = if (hit != null) sin(hit.done * 19f) * (1 - hit.done) * 9f else 0f
                boat(pond.boats[cell], reach.at(cell) + Offset(0f, sin(time * 1.3f + cell * 1.7f) * c * .012f), c, pond.boats[cell] * 90f + sin(time * .9f + cell * 2.3f) * 2.2f + rock)
            }
            for (s in sails) {
                if (s.leaves) {
                    // Slowly off, then faster; rings are left where it has been.
                    val way = s.done * s.done * s.long; val (at, turn) = s.place(way)
                    for (k in 1..3) { val back = way - k * c * .55f; if (back > 0f) drawCircle(Color.White.copy(alpha = .3f * (1 - s.done) / k), c * (.1f + .07f * k), s.place(back).first, style = Stroke(c * .03f)) }
                    boat(s.kind, at, c, turn, (1.6f - s.done * 1.6f).coerceIn(0f, 1f))
                } else {
                    val (at, turn) = s.place(sin(s.done * Math.PI).toFloat() * s.long)
                    val home = pond.boats[s.cell] * 90f
                    boat(s.kind, at, c, if (s.done < .5f) turn else home + ((turn - home + 540f) % 360f - 180f) * (2 - 2 * s.done))
                }
            }
            for (f in flies) { val a = (f.life * 3).coerceAtMost(1f) * (.5f + .5f * sin(time * 4f + f.beat)); drawCircle(Color(0xFFFFD98A).copy(alpha = .25f * a), f.size * 3.2f, f.at); drawCircle(Color(0xFFFFF6DC).copy(alpha = a), f.size, f.at) }
        }
        // What lies on the pond, said cell by cell for a screen reader; a boat can be sent off from here too.
        if (version >= 0 && !finished) for (cell in 0 until pond.cells) {
            val what = when {
                sailing.there(cell) -> "${SIDES[pond.boats[cell]]}쪽으로 가는 종이배"
                pond.pads[cell] -> "연잎"
                pond.flows[cell] >= 0 -> "${SIDES[pond.flows[cell]]}쪽으로 흐르는 물살"
                else -> continue
            }
            val at = reach.at(cell) - Offset(reach.cell / 2, reach.cell / 2)
            Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }.size((reach.cell / px).dp).semantics {
                contentDescription = "${cell / pond.wide + 1}행 ${cell % pond.wide + 1}열, $what"
                if (sailing.there(cell)) onClick("띄워 보내기") { send(cell); true }
            })
        }
        Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${pond.number}번째 연못", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = water.ink)
            Text(if (version >= 0) "${sailing.left}척 남음 · ${water.name}" else "", Modifier.weight(1f).padding(start = 10.dp), color = water.ink, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", water.ink, setSound)
            Tool(Icons.Outlined.GridView, "배를 보낸 연못 보기", water.ink, album)
        }
        if (!finished) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (pond.number < 3) "배를 누르면 뱃머리 쪽으로 떠나요. 앞이 막힌 배는 돌아와요"
                else if (pond.number in 4..5) "연잎은 비켜 주지 않아요" else if (pond.number in 10..11) "물살을 만나면 물살 따라 돌아요" else "",
                Modifier.weight(1f).padding(start = 4.dp), color = water.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(Icons.AutoMirrored.Outlined.Undo, "한 척 되돌리기", water.ink) { if (sailing.undo()) { sails.clear(); version++; save(sailing.log); sound.tok(.18f) } }
            Tool(Icons.Outlined.Lightbulb, "한 척 띄워 주기", water.ink) { sailing.hint()?.let { send(it) } }
        }
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).fillMaxWidth(if (wide) .42f else 1f), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
                Text("종이배 ${pond.count}척이\n모두 떠났어요", color = water.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text(if (sailing.bumps == 0) "한 번도 부딪히지 않았어요." else WORDS[pond.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = water.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(water.ink, water.ground)) { Text("다음 연못으로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Water, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 배를 보낸 연못이\n없어요" else "배를 모두 보낸 연못\n${done}곳", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Pond, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Pond(i).let { it to portrait(it) } } }
            val light = card?.first?.water ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 연못" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Water) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
