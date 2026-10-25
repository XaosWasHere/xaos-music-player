package xaos.desktop.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import xaos.desktop.theme.Xaos
import xaos.desktop.theme.dotGlyph
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Dove sta il logo nella barra laterale, in pixel della finestra: l'animazione d'avvio finisce lì. */
object IntroTargets {
    var logo by mutableStateOf<Rect?>(null)
}

/**
 * L'animazione d'avvio. Il pallino d'accento diventa il disco di un
 * giradischi; il disco si divide nelle due bobine di una musicassetta; le
 * linee della cassetta si sciolgono in puntini che formano XAOS; il pallino
 * va al suo posto dopo la S, e la scritta si posa dove sta il logo nella
 * barra laterale. Intanto i puntini dello sfondo si accendono a onda dal
 * centro. Alla fine si dissolve e sotto c'è già l'interfaccia.
 *
 * Un clic la salta.
 */
@Composable
fun StartupIntro(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Xaos.colors
    var t by remember { mutableFloatStateOf(0f) }
    var skip by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        var clock = 0f
        while (true) {
            val now = withFrameNanos { it }
            // Al più un fotogramma per volta: se la finestra si blocca un attimo
            // (l'interfaccia che si compone sotto), l'animazione aspetta invece
            // di saltarne un pezzo.
            clock += ((now - last) / 1e9f).coerceAtMost(MAX_STEP)
            last = now
            t = clock + skip
            if (t >= T_END) break
        }
        onFinished()
    }
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - smooth((t - T_FADE) / (T_END - T_FADE)) }
            .pointerInput(Unit) { detectTapGestures { if (t < T_FADE) skip += T_FADE - t } }
            .drawWithCache {
                val g = IntroGeometry(this, size)
                onDrawBehind { drawIntro(g, t, colors) }
            },
    )
}

/** Tutto quello che dipende solo dalla misura della finestra: si calcola una volta. */
private class IntroGeometry(density: androidx.compose.ui.unit.Density, val size: Size) {
    val width = size.width
    val height = size.height
    val c = Offset(width / 2, height / 2)
    val disc = min(with(density) { 110.dp.toPx() }, min(size.width, size.height) * 0.2f)
    val reel = disc * 0.5f
    val split = disc * 1.05f
    val pad = reel * 0.55f
    val hub = reel * 0.32f
    val stroke = with(density) { 1.5.dp.toPx() }
    val tinyDot = with(density) { 1.6.dp.toPx() }

    // ---- la cassetta, con le bobine già al loro posto
    val left = c + Offset(-split, 0f)
    val right = c + Offset(split, 0f)
    val bodyW = 2 * split + 2 * reel + 2 * pad
    val bodyH = 2 * reel + 2.6f * pad
    val bodyTop = c.y - reel - pad
    val body = Path().apply {
        addRoundRect(RoundRect(Rect(Offset(c.x - bodyW / 2, bodyTop), Size(bodyW, bodyH)), CornerRadius(pad * 0.6f)))
    }
    val bottom = bodyTop + bodyH
    /** Il trapezio in basso, dove il nastro esce. */
    val notch = Path().apply {
        moveTo(c.x - bodyW * 0.32f, bottom)
        lineTo(c.x - bodyW * 0.25f, bottom - pad * 0.95f)
        lineTo(c.x + bodyW * 0.25f, bottom - pad * 0.95f)
        lineTo(c.x + bodyW * 0.32f, bottom)
    }
    val rollerY = c.y + reel + pad * 0.55f
    val roller1 = Offset(c.x - split * 0.45f, rollerY)
    val roller2 = Offset(c.x + split * 0.45f, rollerY)
    val rollerR = reel * 0.1f
    val tape = Path().apply {
        moveTo(left.x + reel * 0.5f, left.y + reel * 0.866f)
        lineTo(roller1.x, roller1.y + rollerR)
        lineTo(roller2.x, roller2.y + rollerR)
        lineTo(right.x - reel * 0.5f, right.y + reel * 0.866f)
    }
    val reelRings = listOf(left, right).map { o -> Path().apply { addOval(Rect(o, reel)) } }
    val strokes = listOf(body, notch, tape) + reelRings

    // ---- la scritta grande al centro: XAOS, con lo spazio fra A e O proprio al centro
    val pitch = min(with(density) { 14.dp.toPx() }, size.width / 34f)
    val wordLeft = c.x - 11.5f * pitch
    val wordTop = c.y - 3.5f * pitch
    val word = Rect(Offset(wordLeft, wordTop), Size(23 * pitch, 7 * pitch))
    val targets: List<Offset> = buildList {
        "XAOS".forEachIndexed { l, ch ->
            dotGlyph(ch).forEachIndexed { row, bits ->
                bits.forEachIndexed { col, bit ->
                    if (bit == '1') add(Offset(wordLeft + (l * 6 + col + 0.5f) * pitch, wordTop + (row + 0.5f) * pitch))
                }
            }
        }
    }.sortedWith(compareBy({ it.x }, { it.y }))
    /** Il pallino dopo la S, come nel logo: 8 dp di spazio, 7 dp di diametro, 2 dp sopra la base. */
    val logoScale = pitch / with(density) { 4.dp.toPx() }
    val dotFinal = Offset(
        word.right + with(density) { (8 + 3.5f).dp.toPx() } * logoScale,
        word.bottom - with(density) { (2 + 3.5f).dp.toPx() } * logoScale,
    )
    val dotFinalR = with(density) { 3.5.dp.toPx() } * logoScale

    // ---- le linee che si sciolgono: punti presi lungo i tratti, ognuno con la sua lettera
    val sources: List<Offset> = run {
        val measures = strokes.map { PathMeasure().apply { setPath(it, false) } }
        val total = measures.sumOf { it.length.toDouble() }.toFloat()
        val n = SOURCES
        buildList {
            measures.forEach { m ->
                val count = (n * m.length / total).toInt().coerceAtLeast(2)
                for (i in 0 until count) add(m.getPosition(m.length * (i + 0.5f) / count))
            }
        }.sortedWith(compareBy({ it.x }, { it.y }))
    }

    // ---- i puntini dello sfondo, alla stessa distanza di quelli dell'interfaccia
    val step = with(density) { 16.dp.toPx() }
    val grid: List<Offset> = buildList {
        var y = step / 2
        while (y < height) {
            var x = step / 2
            while (x < width) {
                add(Offset(x, y)); x += step
            }
            y += step
        }
    }
    val gridDist = FloatArray(grid.size) { (grid[it] - c).getDistance() }
    val diagonal = hypot(size.width, size.height) / 2
    val gridDot = with(density) { 1.dp.toPx() }
    val crestDot = with(density) { 1.6.dp.toPx() }
}

private fun DrawScope.drawIntro(g: IntroGeometry, t: Float, colors: xaos.desktop.theme.XaosPalette) {
    drawRect(colors.background)
    drawWave(g, t, colors)

    // Il pallino c'è già al primo fotogramma: la finestra si apre su di lui.
    val pop = 1f
    val discIn = easeOutCubic((t - T_DISC0) / (T_DISC1 - T_DISC0))
    val m = smooth((t - T_SPLIT0) / (T_SPLIT1 - T_SPLIT0))
    val cassette = smooth((t - T_CAS0) / (T_CAS1 - T_CAS0))
    val dissolve = smooth((t - T_DISS0) / (T_DISS1 - T_DISS0))
    val solid = 1f - dissolve
    val spin = (t - T_DISC0).coerceAtLeast(0f) * 2.6f

    // ---- il disco, poi le due bobine (due copie che si allontanano)
    if (discIn > 0f && solid > 0f) {
        for (side in listOf(-1f, 1f)) {
            val center = g.c + Offset(side * g.split * m, 0f)
            val r = (g.disc + (g.reel - g.disc) * m) * discIn
            drawCircle(colors.surface.copy(alpha = solid), r, center)
            drawCircle(colors.line.copy(alpha = solid), r, center, style = Stroke(g.stroke))
            // I solchi: si accendono uno dopo l'altro verso il bordo.
            for (k in 0 until 5) {
                val on = smooth((t - T_DISC0 - 0.08f * k) / 0.25f) * solid * (1f - 0.6f * m)
                if (on > 0f) drawCircle(colors.inkTertiary.copy(alpha = 0.45f * on), r * (0.45f + 0.11f * k), center, style = Stroke(g.stroke * 0.7f))
            }
            // Due segni che girano: si vede che il disco va.
            rotate(spin * 57.3f, center) {
                for (k in 0 until 2) {
                    val a = k * PI.toFloat()
                    val dir = Offset(cos(a), sin(a))
                    drawLine(colors.inkSecondary.copy(alpha = 0.7f * solid), center + dir * (r * 0.62f), center + dir * (r * 0.86f), g.stroke, StrokeCap.Round)
                }
            }
            // Il mozzo della bobina: anello, foro e tre denti, quando il disco si divide.
            if (m > 0f) {
                val hubR = g.hub * m
                drawCircle(colors.ink.copy(alpha = m * solid), hubR, center)
                drawCircle(colors.background.copy(alpha = m * solid), hubR * 0.69f, center)
                for (k in 0 until 3) {
                    val a = spin + k * 2.0944f
                    drawCircle(colors.ink.copy(alpha = m * solid), hubR * 0.19f, center + Offset(cos(a), sin(a)) * (hubR * 0.62f))
                }
            }
        }
    }

    // ---- il resto della cassetta: corpo, nastro, rulli, testina, che si disegnano
    if (cassette > 0f && solid > 0f) {
        val ink = colors.inkSecondary.copy(alpha = solid)
        listOf(g.body, g.notch, g.tape).forEach { path ->
            drawPath(trim(path, cassette), ink, style = Stroke(g.stroke, cap = StrokeCap.Round))
        }
        for (o in listOf(g.roller1, g.roller2)) {
            drawCircle(ink.copy(alpha = ink.alpha * cassette), g.rollerR, o)
            drawCircle(colors.background.copy(alpha = solid * cassette), g.rollerR * 0.5f, o)
        }
        val head = Size(g.reel * 0.24f, g.reel * 0.16f)
        drawRect(colors.ink.copy(alpha = solid * cassette), Offset(g.c.x - head.width / 2, g.rollerY - head.height / 2), head)
    }

    // ---- i puntini: dalle linee della cassetta alle lettere
    if (dissolve > 0f) {
        val n = g.sources.size
        val targets = g.targets
        val logo = logoTransform(g, t)
        for (i in 0 until n) {
            val target = targets[i * targets.size / n]
            // Partono un po' sfasati, da sinistra: la scritta si compone come un'onda.
            val f = smooth((t - T_FLY0 - 0.22f * i / n) / (T_FLY1 - T_FLY0 - 0.22f))
            val from = g.sources[i]
            val lift = sin(f * PI.toFloat()) * g.pitch * 1.6f * if (i % 2 == 0) 1f else -1f
            val p = from + (target - from) * f + Offset(0f, lift)
            val r = g.tinyDot + (g.pitch * 0.36f - g.tinyDot) * f
            drawCircle(colors.ink.copy(alpha = dissolve), r * logo.scale, logo.map(p))
        }
    }

    // ---- il pallino d'accento: dal centro al disco, alle bobine, al suo posto
    drawAccent(g, t, pop, discIn, m, dissolve, colors)
}

/** La scritta, dal centro al logo della barra laterale. */
private class LogoTransform(val from: Rect, val to: Rect?, val k: Float) {
    val scale: Float = if (to == null) 1f else 1f + (to.width / from.width - 1f) * k
    fun map(p: Offset): Offset {
        if (to == null) return p
        val origin = from.topLeft + (to.topLeft - from.topLeft) * k
        return origin + (p - from.topLeft) * scale
    }
}

private fun logoTransform(g: IntroGeometry, t: Float) =
    LogoTransform(g.word, IntroTargets.logo, smooth((t - T_MOVE0) / (T_MOVE1 - T_MOVE0)))

private fun DrawScope.drawAccent(g: IntroGeometry, t: Float, pop: Float, discIn: Float, m: Float, dissolve: Float, colors: xaos.desktop.theme.XaosPalette) {
    if (pop <= 0f) return
    val accent = colors.accent
    val dotR = with(this) { 8.dp.toPx() }
    if (dissolve <= 0f) {
        // Il pallino, poi l'etichetta del disco, poi il centro delle due bobine.
        val label = dotR + (g.disc * 0.3f - dotR) * discIn
        val r = (label + (g.hub * 0.25f - label) * m) * pop
        for (side in listOf(-1f, 1f)) drawCircle(accent, r, g.c + Offset(side * g.split * m, 0f))
        if (m < 0.5f && discIn > 0f) drawCircle(colors.background, r * 0.12f * (1f - m * 2f), g.c)
        return
    }
    // Le due bobine si sciolgono e i loro centri si riuniscono in un pallino solo, fra la A e la O.
    val hop = smooth((t - T_HOP0) / (T_HOP1 - T_HOP0))
    val logo = logoTransform(g, t)
    val start = g.hub * 0.25f
    val r = start + (g.dotFinalR - start) * dissolve
    if (hop <= 0f) {
        for (side in listOf(-1f, 1f)) {
            val p = g.c + Offset(side * g.split * (1f - dissolve), 0f)
            drawCircle(accent, r * logo.scale, logo.map(p))
        }
        return
    }
    // Poi salta al suo posto, dopo la S.
    val arc = sin(hop * PI.toFloat()) * g.pitch * 5.5f
    val p = g.c + (g.dotFinal - g.c) * hop - Offset(0f, arc)
    drawCircle(accent, g.dotFinalR * logo.scale, logo.map(p))
}

/** I puntini dello sfondo si accendono con un'onda che parte dal centro; il fronte è d'accento. */
private fun DrawScope.drawWave(g: IntroGeometry, t: Float, colors: xaos.desktop.theme.XaosPalette) {
    if (t < T_WAVE0 || colors.dot.alpha == 0f) return
    val front = (t - T_WAVE0) / T_WAVE * (g.diagonal + WAVE_SOFT_PX)
    val levels = Array(4) { ArrayList<Offset>() }
    for (i in g.grid.indices) {
        val d = g.gridDist[i]
        if (d > front) continue
        val on = ((front - d) / WAVE_SOFT_PX).coerceIn(0f, 1f)
        levels[min(3, (on * 4).toInt())] += g.grid[i]
        val crest = 1f - abs(front - d) / WAVE_FRONT_PX
        if (crest > 0f) drawCircle(colors.accent.copy(alpha = 0.85f * crest), g.crestDot, g.grid[i])
    }
    levels.forEachIndexed { level, points ->
        if (points.isNotEmpty()) {
            drawPoints(points, PointMode.Points, colors.dot.copy(alpha = colors.dot.alpha * (level + 1) / 4f), strokeWidth = g.gridDot, cap = StrokeCap.Round)
        }
    }
}

/** Il tratto iniziale di [path], fino alla frazione [f]. */
private fun trim(path: Path, f: Float): Path {
    if (f >= 1f) return path
    val measure = PathMeasure().apply { setPath(path, false) }
    return Path().also { measure.getSegment(0f, measure.length * f, it, true) }
}

private fun smooth(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    return v * v * (3 - 2 * v)
}

private fun easeOutCubic(x: Float): Float {
    val v = 1f - x.coerceIn(0f, 1f)
    return 1f - v * v * v
}

private operator fun Offset.times(f: Float) = Offset(x * f, y * f)

// I tempi, in secondi dall'apertura della finestra.
/** Il passo massimo dell'orologio dell'animazione, in secondi. */
private const val MAX_STEP = 1f / 30f
private const val T_DISC0 = 0.28f
private const val T_DISC1 = 0.78f
private const val T_WAVE0 = 0.30f
private const val T_WAVE = 1.4f
private const val T_SPLIT0 = 0.85f
private const val T_SPLIT1 = 1.4f
private const val T_CAS0 = 1.05f
private const val T_CAS1 = 1.5f
private const val T_DISS0 = 1.6f
private const val T_DISS1 = 1.85f
private const val T_FLY0 = 1.8f
private const val T_FLY1 = 2.45f
private const val T_HOP0 = 2.45f
private const val T_HOP1 = 2.8f
private const val T_MOVE0 = 2.85f
private const val T_MOVE1 = 3.3f
private const val T_FADE = 3.25f
private const val T_END = 3.65f

private const val SOURCES = 160
private const val WAVE_SOFT_PX = 90f
private const val WAVE_FRONT_PX = 34f
