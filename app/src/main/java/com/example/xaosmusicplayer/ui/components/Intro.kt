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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
 * L'animazione d'avvio, la stessa del PC, in meno di due secondi. Il pallino
 * d'accento salta fuori e diventa il disco di un giradischi; il disco si
 * scioglie in puntini che formano XAOS; il pallino salta al suo posto dopo la
 * S e rimbalza. Intanto i puntini dello sfondo si accendono a onda dal centro.
 * Alla fine si dissolve e sotto c'è già l'app. Sul telefono non c'è un logo
 * dove posarsi: la scritta resta al centro.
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
    val stroke = with(density) { 1.5.dp.toPx() }
    val tinyDot = with(density) { 1.6.dp.toPx() }
    val dotR = with(density) { 8.dp.toPx() }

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

    // ---- il disco che si scioglie: punti presi lungo il bordo e i solchi, ognuno con la sua lettera
    val rings = listOf(1f) + GROOVES
    val sources: List<Offset> = run {
        val total = rings.sum()
        buildList {
            rings.forEach { k ->
                val count = (SOURCES * k / total).toInt().coerceAtLeast(4)
                for (i in 0 until count) {
                    val a = 2 * PI.toFloat() * (i + 0.5f) / count
                    add(c + Offset(cos(a), sin(a)) * (disc * k))
                }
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
    val dissolve = smooth((t - T_DISS0) / (T_DISS1 - T_DISS0))
    val solid = 1f - dissolve
    val spin = (t - T_DISC0).coerceAtLeast(0f) * 4f

    // ---- il disco, che gira
    if (discIn > 0f && solid > 0f) {
        val r = g.disc * discIn
        drawCircle(colors.surface.copy(alpha = solid), r, g.c)
        drawCircle(colors.line.copy(alpha = solid), r, g.c, style = Stroke(g.stroke))
        // I solchi: si accendono uno dopo l'altro verso il bordo.
        GROOVES.forEachIndexed { k, groove ->
            val on = smooth((t - T_DISC0 - 0.04f * k) / 0.15f) * solid
            if (on > 0f) drawCircle(colors.inkTertiary.copy(alpha = 0.45f * on), r * groove, g.c, style = Stroke(g.stroke * 0.7f))
        }
        // Due segni che girano: si vede che il disco va.
        rotate(spin * 57.3f, g.c) {
            for (k in 0 until 2) {
                val a = k * PI.toFloat()
                val dir = Offset(cos(a), sin(a))
                drawLine(colors.inkSecondary.copy(alpha = 0.7f * solid), g.c + dir * (r * 0.62f), g.c + dir * (r * 0.86f), g.stroke, StrokeCap.Round)
            }
        }
    }

    // ---- i puntini: dal bordo e dai solchi del disco alle lettere
    if (dissolve > 0f) {
        val n = g.sources.size
        val targets = g.targets
        val logo = logoTransform(g, t)
        for (i in 0 until n) {
            val target = targets[i * targets.size / n]
            // Partono un po' sfasati, da sinistra: la scritta si compone come
            // un'onda, e ogni puntino supera la sua casella e ci ricade.
            val x = (t - T_FLY0 - STAGGER * i / n) / (T_FLY1 - T_FLY0 - STAGGER)
            val f = easeOutBack(x, 1.7f)
            val from = g.sources[i]
            val lift = sin(x.coerceIn(0f, 1f) * PI.toFloat()) * g.pitch * 1.6f * if (i % 2 == 0) 1f else -1f
            val p = from + (target - from) * f + Offset(0f, lift)
            val r = g.tinyDot + (g.pitch * 0.36f - g.tinyDot) * f
            drawCircle(colors.ink.copy(alpha = dissolve), r * logo.scale, logo.map(p))
        }
    }

    // ---- il pallino d'accento: dal centro all'etichetta del disco, al suo posto dopo la S
    drawAccent(g, t, pop, discIn, dissolve, colors)
}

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

/**
 * Il pallino, poi l'etichetta del disco; quando il disco si scioglie torna
 * piccolo, si raccoglie, salta al suo posto dopo la S e ci rimbalza una
 * volta, schiacciandosi un po' a ogni contatto.
 */
private fun DrawScope.drawAccent(g: IntroGeometry, t: Float, pop: Float, discIn: Float, dissolve: Float, colors: XaosPalette) {
    if (pop <= 0f) return
    val accent = colors.accent
    val logo = logoTransform(g, t)
    if (t < T_HOP0) {
        val label = (g.dotR + (g.disc * 0.3f - g.dotR) * discIn) * pop
        val r = label + (g.dotFinalR - label) * dissolve
        // Si raccoglie prima di saltare.
        val crouch = smooth((t - T_HOP0 + 0.1f) / 0.1f) * 0.35f
        drawBlob(accent, logo.map(g.c), r * logo.scale, crouch)
        if (dissolve < 1f && discIn > 0f) drawCircle(colors.background.copy(alpha = 1f - dissolve), r * 0.12f, g.c)
        return
    }
    val r = g.dotFinalR * logo.scale
    if (t < T_HOP1) {
        val jump = (t - T_HOP0) / (T_HOP1 - T_HOP0)
        // Una parabola, più veloce in salita e in discesa, lenta in cima.
        val p = g.c + (g.dotFinal - g.c) * smooth(jump) - Offset(0f, 4f * jump * (1f - jump) * g.pitch * 5.5f)
        // Allungato mentre vola, schiacciato quando parte e quando tocca.
        val squash = contact(jump) * 0.35f - (1f - contact(jump)) * 0.12f
        drawBlob(accent, logo.map(p), r, squash)
        return
    }
    // Un rimbalzo dopo l'atterraggio.
    val u = (t - T_HOP1) / T_BOUNCE
    if (u < 1f) {
        val p = g.dotFinal - Offset(0f, 4f * u * (1f - u) * g.pitch * BOUNCE_HEIGHT)
        drawBlob(accent, logo.map(p), r, contact(u) * 0.3f)
        return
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

private fun smooth(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    return v * v * (3 - 2 * v)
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

private operator fun Offset.times(f: Float) = Offset(x * f, y * f)

/** I solchi del disco, come frazione del raggio. */
private val GROOVES = listOf(0.45f, 0.56f, 0.67f, 0.78f, 0.89f)

// I tempi, in secondi da quando l'app è pronta sotto: in tutto meno di due.
/** Il passo massimo dell'orologio dell'animazione, in secondi. */
private const val MAX_STEP = 1f / 30f
private const val T_POP0 = 0f
private const val T_POP1 = 0.15f
private const val T_DISC0 = 0.1f
private const val T_DISC1 = 0.5f
private const val T_WAVE0 = 0.1f
private const val T_WAVE = 0.9f
private const val T_DISS0 = 0.5f
private const val T_DISS1 = 0.65f
private const val T_FLY0 = 0.5f
private const val T_FLY1 = 0.95f
/** Quanto parte dopo l'ultimo puntino rispetto al primo. */
private const val STAGGER = 0.12f
private const val T_HOP0 = 0.95f
private const val T_HOP1 = 1.2f
private const val T_BOUNCE = 0.14f
/** L'altezza del rimbalzo, in puntini della scritta. */
private const val BOUNCE_HEIGHT = 1.1f
private const val T_MOVE0 = 1.38f
private const val T_MOVE1 = 1.7f
private const val T_FADE = 1.6f
private const val T_END = 1.9f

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
