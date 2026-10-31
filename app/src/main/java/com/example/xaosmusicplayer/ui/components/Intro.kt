package com.example.xaosmusicplayer.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.xaosmusicplayer.ui.theme.Xaos
import com.example.xaosmusicplayer.ui.theme.XaosPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** L'animazione si vede una volta per avvio dell'app, non a ogni rotazione dello schermo. */
object IntroState {
    var played = false
}

/**
 * L'animazione d'avvio, la stessa del PC. Il pallino d'accento salta fuori e
 * diventa il disco di un giradischi; il disco si divide nelle due bobine di
 * una musicassetta; le linee della cassetta si sciolgono in puntini che
 * formano XAOS; il pallino salta al suo posto dopo la S e rimbalza. Intanto i
 * puntini dello sfondo si accendono a onda dal centro. Alla fine si dissolve
 * e sotto c'è già l'app. Sul telefono non c'è un logo dove posarsi: la
 * scritta resta al centro.
 *
 * L'orologio parte dopo il primo fotogramma, quello che compone l'app sotto:
 * è lungo, e fin lì si vede solo il fondo, non un pallino fermo ad aspettare.
 *
 * Un tocco la salta.
 */
@Composable
fun StartupIntro(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Xaos.colors
    var t by remember { mutableFloatStateOf(0f) }
    var skip by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        // Il fotogramma che compone l'app, poi si parte.
        withFrameNanos { }
        var last = withFrameNanos { it }
        var clock = 0f
        while (true) {
            val now = withFrameNanos { it }
            // Al più un fotogramma per volta: se la finestra si blocca un attimo
            // (una copertina che si carica sotto), l'animazione aspetta invece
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
    val dotR = with(density) { 8.dp.toPx() }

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
            GLYPHS.getValue(ch).forEachIndexed { row, bits ->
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

    // ---- i puntini dello sfondo, negli stessi punti di quelli dell'app (vedi dotGrid)
    val step = with(density) { DotGridSpacing.toPx() }.roundToInt().coerceAtLeast(2).toFloat()
    val grid: List<Offset> = buildList {
        var y = floor(step / 2f)
        while (y < height) {
            var x = floor((width % step) / 2f + step / 2f)
            while (x < width) {
                add(Offset(x, y)); x += step
            }
            y += step
        }
    }
    val gridDist = FloatArray(grid.size) { (grid[it] - c).getDistance() }
    val diagonal = hypot(size.width, size.height) / 2
    val gridDot = with(density) { DotGridRadius.toPx() * 2 }
    val crestDot = with(density) { 1.6.dp.toPx() }
}

private fun DrawScope.drawIntro(g: IntroGeometry, t: Float, colors: XaosPalette) {
    drawRect(colors.background)
    drawWave(g, t, colors)

    // Ogni passaggio arriva oltre e torna indietro, come una molla: per le
    // misure si usa la molla, per le trasparenze la curva morbida, che non
    // supera mai 1.
    val pop = easeOutBack((t - T_POP0) / (T_POP1 - T_POP0), 3f)
    val discIn = spring((t - T_DISC0) / (T_DISC1 - T_DISC0))
    val m = smooth((t - T_SPLIT0) / (T_SPLIT1 - T_SPLIT0))
    val spread = spring((t - T_SPLIT0) / (T_SPLIT1 - T_SPLIT0))
    val cassette = easeOutCubic((t - T_CAS0) / (T_CAS1 - T_CAS0))
    val dissolve = smooth((t - T_DISS0) / (T_DISS1 - T_DISS0))
    val solid = 1f - dissolve
    val spin = (t - T_DISC0).coerceAtLeast(0f) * 2.6f
    // Quando la cassetta si chiude fa "boing": si gonfia un attimo e torna.
    val boing = 1f + 0.07f * wobble((t - T_BOING0) / (T_BOING1 - T_BOING0))

    scale(boing, g.c) {
        // ---- il disco, poi le due bobine (due copie che si allontanano)
        if (discIn > 0f && solid > 0f) {
            for (side in listOf(-1f, 1f)) {
                val center = g.c + Offset(side * g.split * spread, 0f)
                val r = (g.disc + (g.reel - g.disc) * spread) * discIn
                drawCircle(colors.surface.copy(alpha = solid), r, center)
                drawCircle(colors.line.copy(alpha = solid), r, center, style = Stroke(g.stroke))
                // I solchi: si accendono uno dopo l'altro verso il bordo.
                for (k in 0 until 5) {
                    val on = smooth((t - T_DISC0 - 0.06f * k) / 0.2f) * solid * (1f - 0.6f * m)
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
                    val hubR = g.hub * spread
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
            // I rulli e la testina saltano fuori quando il nastro arriva.
            val pins = easeOutBack((t - T_CAS1 + 0.15f) / 0.25f, 3f)
            if (pins > 0f) {
                for (o in listOf(g.roller1, g.roller2)) {
                    drawCircle(ink, g.rollerR * pins, o)
                    drawCircle(colors.background.copy(alpha = solid), g.rollerR * 0.5f * pins, o)
                }
                val head = Size(g.reel * 0.24f * pins, g.reel * 0.16f * pins)
                drawRect(colors.ink.copy(alpha = solid), Offset(g.c.x - head.width / 2, g.rollerY - head.height / 2), head)
            }
        }

        // ---- il pallino d'accento finché c'è la cassetta
        if (dissolve <= 0f) drawAccentEarly(g, pop, discIn, m, spread, colors)
    }

    // ---- i puntini: dalle linee della cassetta alle lettere
    if (dissolve > 0f) {
        val n = g.sources.size
        val targets = g.targets
        val logo = logoTransform(g, t)
        for (i in 0 until n) {
            val target = targets[i * targets.size / n]
            // Partono un po' sfasati, da sinistra: la scritta si compone come
            // un'onda, e ogni puntino supera la sua casella e ci ricade.
            val x = (t - T_FLY0 - 0.22f * i / n) / (T_FLY1 - T_FLY0 - 0.22f)
            val f = easeOutBack(x, 1.7f)
            val from = g.boingMapped(g.sources[i], boing)
            val lift = sin(x.coerceIn(0f, 1f) * PI.toFloat()) * g.pitch * 1.6f * if (i % 2 == 0) 1f else -1f
            val p = from + (target - from) * f + Offset(0f, lift)
            val r = g.tinyDot + (g.pitch * 0.36f - g.tinyDot) * f
            drawCircle(colors.ink.copy(alpha = dissolve), r * logo.scale, logo.map(p))
        }
        drawAccentLate(g, t, dissolve, colors)
    }
}

private fun IntroGeometry.boingMapped(p: Offset, boing: Float) = c + (p - c) * boing

/**
 * Alla fine la scritta si ritira un po' mentre sfuma, con un piccolo
 * rimbalzo: sul PC è il viaggio verso il logo della barra laterale.
 */
private class LogoTransform(val center: Offset, val k: Float) {
    val scale: Float = 1f - 0.12f * k
    fun map(p: Offset): Offset = center + (p - center) * scale
}

private fun logoTransform(g: IntroGeometry, t: Float) =
    LogoTransform(g.c, easeOutBack((t - T_MOVE0) / (T_MOVE1 - T_MOVE0), 1.6f))

/** Il pallino, poi l'etichetta del disco, poi il centro delle due bobine. */
private fun DrawScope.drawAccentEarly(g: IntroGeometry, pop: Float, discIn: Float, m: Float, spread: Float, colors: XaosPalette) {
    if (pop <= 0f) return
    val label = g.dotR + (g.disc * 0.3f - g.dotR) * discIn
    val r = (label + (g.hub * 0.25f - label) * m) * pop
    for (side in listOf(-1f, 1f)) drawCircle(colors.accent, r, g.c + Offset(side * g.split * spread, 0f))
    if (m < 0.5f && discIn > 0f) drawCircle(colors.background, r * 0.12f * (1f - m * 2f), g.c)
}

/**
 * Le due bobine si sciolgono e i loro centri si riuniscono in un pallino solo,
 * fra la A e la O. Poi salta al suo posto dopo la S, ci rimbalza due volte e
 * a ogni contatto si schiaccia un po'.
 */
private fun DrawScope.drawAccentLate(g: IntroGeometry, t: Float, dissolve: Float, colors: XaosPalette) {
    val accent = colors.accent
    val logo = logoTransform(g, t)
    val start = g.hub * 0.25f
    val jump = ((t - T_HOP0) / (T_HOP1 - T_HOP0)).coerceIn(0f, 1f)
    if (t < T_HOP0) {
        val r = start + (g.dotFinalR - start) * dissolve
        // Si raccoglie prima di saltare.
        val crouch = smooth((t - T_HOP0 + 0.12f) / 0.12f) * 0.35f
        for (side in listOf(-1f, 1f)) {
            val p = g.c + Offset(side * g.split * (1f - dissolve), 0f)
            drawBlob(accent, logo.map(p), r * logo.scale, crouch)
        }
        return
    }
    val r = g.dotFinalR * logo.scale
    if (t < T_HOP1) {
        // Una parabola, più veloce in salita e in discesa, lenta in cima.
        val p = g.c + (g.dotFinal - g.c) * smooth(jump) - Offset(0f, 4f * jump * (1f - jump) * g.pitch * 5.5f)
        // Allungato mentre vola, schiacciato quando parte e quando tocca.
        val squash = contact(jump) * 0.35f - (1f - contact(jump)) * 0.12f
        drawBlob(accent, logo.map(p), r, squash)
        return
    }
    // I rimbalzi dopo l'atterraggio, sempre più bassi.
    var dt = t - T_HOP1
    for (b in BOUNCES) {
        if (dt < b.first) {
            val u = dt / b.first
            val p = g.dotFinal - Offset(0f, 4f * u * (1f - u) * g.pitch * b.second)
            drawBlob(accent, logo.map(p), r, contact(u) * 0.3f * b.second / BOUNCES[0].second)
            return
        }
        dt -= b.first
    }
    drawBlob(accent, logo.map(g.dotFinal), r, 0f)
}

/** Quanto si è vicini a un contatto (inizio o fine di un salto): 1 al contatto, 0 a metà. */
private fun contact(u: Float) = (1f - min(u, 1f - u) / 0.22f).coerceIn(0f, 1f)

/** Un pallino schiacciato di [squash] (negativo: allungato), appoggiato sulla sua base. */
private fun DrawScope.drawBlob(color: androidx.compose.ui.graphics.Color, center: Offset, r: Float, squash: Float) {
    val w = r * (1f + squash)
    val h = r * (1f - squash)
    drawOval(color, Offset(center.x - w, center.y + r - 2 * h), Size(2 * w, 2 * h))
}

/** I puntini dello sfondo si accendono con un'onda che parte dal centro; il fronte è d'accento. */
private fun DrawScope.drawWave(g: IntroGeometry, t: Float, colors: XaosPalette) {
    if (t < T_WAVE0 || colors.dot.alpha == 0f) return
    val front = (t - T_WAVE0) / T_WAVE * (g.diagonal + WAVE_SOFT_PX)
    val levels = Array(4) { ArrayList<Offset>() }
    for (i in g.grid.indices) {
        val d = g.gridDist[i]
        if (d > front) continue
        val on = ((front - d) / WAVE_SOFT_PX).coerceIn(0f, 1f)
        levels[min(3, (on * 4).toInt())] += g.grid[i]
        val crest = 1f - abs(front - d) / WAVE_FRONT_PX
        if (crest > 0f) drawCircle(colors.accent.copy(alpha = 0.85f * crest), g.crestDot * (1f + 0.6f * crest), g.grid[i])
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

/** Arriva oltre la fine e ci torna: [over] dice quanto la supera. */
private fun easeOutBack(x: Float, over: Float = 1.7f): Float {
    val v = x.coerceIn(0f, 1f) - 1f
    return 1f + (over + 1f) * v * v * v + over * v * v
}

/** Una molla: supera la fine di circa il 13%, oscilla un paio di volte e si ferma lì. */
private fun spring(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    if (v >= 1f) return 1f
    return 1f - exp(-5f * v) * cos(2.5f * PI.toFloat() * v)
}

/** Un colpo che parte da 0, sale, scende un po' sotto e torna a 0. */
private fun wobble(x: Float): Float {
    if (x <= 0f || x >= 1f) return 0f
    return exp(-3f * x) * sin(3f * PI.toFloat() * x)
}

private operator fun Offset.times(f: Float) = Offset(x * f, y * f)

// I tempi, in secondi da quando l'app è pronta sotto.
/** Il passo massimo dell'orologio dell'animazione, in secondi. */
private const val MAX_STEP = 1f / 30f
private const val T_POP0 = 0f
private const val T_POP1 = 0.22f
private const val T_DISC0 = 0.2f
private const val T_DISC1 = 0.8f
private const val T_WAVE0 = 0.2f
private const val T_WAVE = 1.4f
private const val T_SPLIT0 = 0.8f
private const val T_SPLIT1 = 1.45f
private const val T_CAS0 = 0.95f
private const val T_CAS1 = 1.4f
private const val T_BOING0 = 1.35f
private const val T_BOING1 = 1.75f
private const val T_DISS0 = 1.65f
private const val T_DISS1 = 1.9f
private const val T_FLY0 = 1.85f
private const val T_FLY1 = 2.5f
private const val T_HOP0 = 2.5f
private const val T_HOP1 = 2.84f
/** I rimbalzi dopo il salto: durata in secondi e altezza in puntini della scritta. */
private val BOUNCES = listOf(0.2f to 1.3f, 0.13f to 0.45f)
private const val T_MOVE0 = 3.2f
private const val T_MOVE1 = 3.6f
private const val T_FADE = 3.3f
private const val T_END = 3.65f

private const val SOURCES = 160

/** Le quattro lettere, nello stesso carattere a puntini 5×7 del PC. */
private val GLYPHS = mapOf(
    'X' to listOf("10001", "10001", "01010", "00100", "01010", "10001", "10001"),
    'A' to listOf("01110", "10001", "10001", "11111", "10001", "10001", "10001"),
    'O' to listOf("01110", "10001", "10001", "10001", "10001", "10001", "01110"),
    'S' to listOf("01111", "10000", "10000", "01110", "00001", "00001", "11110"),
)
private const val WAVE_SOFT_PX = 90f
private const val WAVE_FRONT_PX = 34f
