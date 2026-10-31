package xaos.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeat
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xaos.desktop.FullscreenBackground
import xaos.desktop.library.ArtColorExtractor
import xaos.desktop.library.ArtColors
import xaos.desktop.library.Track
import xaos.desktop.library.rememberArtwork
import xaos.desktop.i18n.t
import xaos.desktop.player.Player
import xaos.desktop.player.RepeatMode
import xaos.desktop.theme.Gap
import xaos.desktop.theme.Xaos
import xaos.desktop.theme.appBackground
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Il player a tutto schermo.
 *
 * Tre fasce: in alto la testata (chiudi, da dove arriva il brano, sfondo); al
 * centro copertina grande e, accanto, titolo, artista e i prossimi brani; in
 * basso avanzamento e comandi, sempre sul fondo pulito perché devono restare
 * leggibili qualunque sia lo sfondo. Dietro, la matrice di punti accesa dalla
 * copertina, come sul telefono.
 */
@Composable
fun FullscreenPlayer(
    player: Player,
    background: FullscreenBackground,
    onBackgroundChange: (FullscreenBackground) -> Unit,
    onClose: () -> Unit,
    lyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    onEditLyrics: (Track) -> Unit,
    onOpenSource: () -> Unit,
) {
    val colors = Xaos.colors
    // Chi suona: il PC, o il telefono quando è lui il dispositivo attivo.
    val shown = rememberShownPlayback(player)
    val current = shown.track
    val isPlaying = shown.playing
    val position = shown.positionMs
    val duration = shown.durationMs
    val shuffle by player.shuffle.collectAsState()
    val repeat by player.repeat.collectAsState()
    val volume by player.volume.collectAsState()
    val upNext by player.upNext.collectAsState()
    val source by player.source.collectAsState()

    val track = current
    // L'artista porta all'artista, come "Vai all'artista" dal menu del brano.
    val actions = LocalTrackActions.current
    val goToArtist: (() -> Unit)? = if (track != null && actions != null) ({ actions.onGoToArtist(track) }) else null

    BoxWithConstraints(Modifier.fillMaxSize().appBackground()) {
        val wideScreen = maxWidth > 1250.dp
        when (background) {
            FullscreenBackground.ARTWORK -> ArtworkWash(track, colors.background)
            // Le onde non stanno dietro: prendono il posto della barra di avanzamento.
            FullscreenBackground.WAVEFORM -> Box(Modifier.fillMaxSize().dotGrid(colors.dot.copy(alpha = colors.dot.alpha * 0.6f), spacing = 20.dp))
            FullscreenBackground.OFF -> Box(Modifier.fillMaxSize().dotGrid(colors.dot.copy(alpha = colors.dot.alpha * 0.6f), spacing = 20.dp))
        }

        Column(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = Gap.xxl)) {
            // ---- testata
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(XaosIcons.ChevronDown, t("Chiudi (Esc)"), onClose, size = 44.dp)
                // Un clic porta dove la coda è partita: l'album, la playlist, i preferiti.
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(
                        Modifier
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                            .pressable(onOpenSource)
                            .padding(horizontal = Gap.m, vertical = Gap.xs),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                    Text(t("IN RIPRODUZIONE DA"), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                    Text(
                        (shown.phone?.let { if (it.pc) t("SU UN ALTRO PC · %s", it.name) else t("SUL TELEFONO · %s", it.name) } ?: source?.displayLabel ?: track?.album?.let { xaos.desktop.library.displayName(it) })?.uppercase() ?: "—",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    }
                }
                // Lo sfondo si sceglie qui, fra le tre modalità.
                Row(horizontalArrangement = Arrangement.spacedBy(Gap.s)) {
                    FullscreenBackground.entries.forEach { mode ->
                        CircleIconButton(
                            icon = mode.icon,
                            contentDescription = t("Sfondo: %s", t(mode.label).lowercase()),
                            onClick = { onBackgroundChange(mode) },
                            size = 36.dp,
                            filled = mode == background,
                        )
                    }
                }
            }

            // ---- copertina e informazioni
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val art = minOf(maxHeight * 0.86f, maxWidth * 0.42f)
                val narrowArt = minOf(art, maxWidth * 0.32f)
                Row(
                    Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Col testo aperto la copertina si fa più piccola e lascia spazio alle righe.
                    ArtworkImage(track, size = if (lyricsOpen) narrowArt else art, corner = 28.dp)
                    Spacer(Modifier.width(56.dp))
                    if (lyricsOpen) {
                        // Sulla copertina e sulla matrice di punti il testo si perde: lì
                        // gli si mette sotto un pannello del colore di fondo, velato.
                        val busy = background == FullscreenBackground.ARTWORK
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .then(
                                    if (busy) Modifier
                                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
                                        .background(colors.background.copy(alpha = 0.84f))
                                        .padding(Gap.panel)
                                    else Modifier
                                ),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        track?.title ?: t("Niente in riproduzione"),
                                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp),
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    ArtistLink(
                                        track?.artist?.let { xaos.desktop.library.displayName(it) } ?: "",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (colors.isDark) colors.accentInk else colors.inkSecondary,
                                        onClick = goToArtist,
                                    )
                                }
                                if (track != null) FavoriteButton(track, size = 44.dp)
                            }
                            Spacer(Modifier.height(Gap.l))
                            LyricsView(player, track, Modifier.weight(1f).fillMaxWidth(), large = true, onEdit = onEditLyrics)
                        }
                    } else Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Gap.m)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AccentDot(size = 7.dp, color = if (isPlaying) colors.accent else colors.inkTertiary)
                            Spacer(Modifier.width(Gap.s))
                            Text(
                                if (isPlaying) t("IN RIPRODUZIONE") else t("IN PAUSA"),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.inkSecondary,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                track?.title ?: t("Niente in riproduzione"),
                                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 44.sp, lineHeight = 52.sp),
                                color = colors.ink,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (track != null) {
                                Spacer(Modifier.width(Gap.l))
                                FavoriteButton(track, size = 48.dp)
                            }
                        }
                        ArtistLink(
                            track?.artist?.let { xaos.desktop.library.displayName(it) } ?: "",
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp),
                            color = if (colors.isDark) colors.accentInk else colors.inkSecondary,
                            onClick = goToArtist,
                        )
                        if (track != null) {
                            Text(
                                listOfNotNull(xaos.desktop.library.displayName(track.album), track.year.takeIf { it > 0 }?.toString())
                                    .joinToString(" · ").uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.inkTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (upNext.isNotEmpty()) {
                            Spacer(Modifier.height(Gap.xl))
                            UpNext(upNext)
                        }
                    }
                }
            }

            // ---- avanzamento e comandi
            if (background == FullscreenBackground.WAVEFORM) {
                Spacer(Modifier.height(Gap.m))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(formatDuration(position), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, modifier = Modifier.width(64.dp).padding(bottom = 22.dp))
                    WaveformBar(player, track, position, duration, Modifier.weight(1f).height(150.dp))
                    Text(
                        formatDuration(duration),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkSecondary,
                        modifier = Modifier.width(64.dp).padding(start = Gap.m, bottom = 22.dp),
                    )
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatDuration(position), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, modifier = Modifier.width(64.dp))
                DotSlider(
                    value = if (duration > 0) position.toFloat() / duration else 0f,
                    modifier = Modifier.weight(1f),
                    color = colors.ink,
                    spacing = 7.dp,
                    radius = 2.dp,
                    onChangeFinished = { shown.seekTo(it) },
                )
                Text(
                    formatDuration(duration),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkSecondary,
                    modifier = Modifier.width(64.dp).padding(start = Gap.m),
                )
            }
            Spacer(Modifier.height(Gap.l))
            Box(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Gap.xl),
                ) {
                    BigModeButton(XaosIcons.Shuffle, t("Casuale"), shuffle && !shown.remote) { shown.toggleShuffle() }
                    CircleIconButton(XaosIcons.Previous, t("Precedente"), { shown.previous() }, size = 56.dp, outlined = false)
                    Box(
                        Modifier.size(76.dp).clip(CircleShape).background(colors.accent, CircleShape).pressable { shown.togglePlayPause() },
                        contentAlignment = Alignment.Center,
                    ) {
                        PlayPauseGlyph(isPlaying, if (isPlaying) t("Pausa (spazio)") else t("Riproduci (spazio)"), colors.onAccent, glyphSize = 36.dp)
                    }
                    CircleIconButton(XaosIcons.Next, t("Successivo"), { shown.next() }, size = 56.dp, outlined = false)
                    BigModeButton(
                        if (repeat == RepeatMode.ONE) XaosIcons.RepeatOne else XaosIcons.Repeat,
                        t("Ripeti"),
                        repeat != RepeatMode.OFF && !shown.remote,
                    ) { shown.cycleRepeat() }
                }
                Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                    BigModeButton(XaosIcons.Mic, if (lyricsOpen) t("Chiudi il testo") else t("Testo"), lyricsOpen, onToggleLyrics)
                    Spacer(Modifier.width(Gap.l))
                    Icon(if (volume == 0) XaosIcons.VolumeOff else XaosIcons.Volume, t("Volume"), tint = colors.inkSecondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(Gap.s))
                    DotSlider(
                        value = volume / 100f,
                        modifier = Modifier.width(if (wideScreen) 150.dp else 90.dp),
                        color = colors.ink,
                        onChange = { player.setVolume((it * 100).toInt()) },
                        onScroll = { dy -> player.setVolume(volume - (dy * VOLUME_STEP).toInt()) },
                    )
                }
                // Su uno schermo stretto i suggerimenti finirebbero sotto i comandi.
                if (wideScreen) {
                    Text(
                        t("ESC O F11 CHIUDE · SPAZIO PLAY/PAUSA · ← → 10 SECONDI"),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                }
            }
        }
    }
}

/** Punti di volume per ogni scatto della rotella. */
private const val VOLUME_STEP = 5

private val FullscreenBackground.icon: ImageVector
    get() = when (this) {
        FullscreenBackground.WAVEFORM -> XaosIcons.Waveform
        FullscreenBackground.ARTWORK -> XaosIcons.GlowArtwork
        FullscreenBackground.OFF -> XaosIcons.GlowOff
    }

@Composable
private fun UpNext(tracks: List<Track>) {
    val colors = Xaos.colors
    Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(Gap.s)) {
        Text(t("A SEGUIRE"), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        tracks.forEach { t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArtworkImage(t, size = 36.dp, corner = 6.dp)
                Spacer(Modifier.width(Gap.m))
                Column {
                    Text(t.title, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(xaos.desktop.library.displayName(t.artist), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun BigModeButton(icon: ImageVector, description: String, active: Boolean, onClick: () -> Unit) {
    val colors = Xaos.colors
    val tint by animateColorAsState(if (active) colors.ink else colors.inkTertiary, label = "fs-mode")
    Box(Modifier.size(48.dp).clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(24.dp))
        if (active) AccentDot(size = 5.dp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp))
    }
}

/**
 * Le onde del brano, alla SoundCloud ma a punti, come la matrice di Nothing:
 * una colonna per ogni tratto della canzone, alta quanto è forte in quel
 * punto, con il riflesso sotto. La parte già ascoltata è accesa, il resto
 * spento, la colonna in corso è d'accento. Fa da barra di avanzamento: un
 * clic ci porta la riproduzione.
 */
@Composable
private fun WaveformBar(player: Player, track: Track?, position: Long, duration: Long, modifier: Modifier) {
    val colors = Xaos.colors
    val bins by produceState<FloatArray?>(null, track?.path, track?.modified) {
        value = null
        value = track?.let { xaos.desktop.library.Waveforms.load(it, player) }
    }
    // Le colonne crescono da zero quando arrivano le onde di un brano nuovo.
    val grow by androidx.compose.animation.core.animateFloatAsState(
        if (bins == null) 0f else 1f,
        tween(700),
        label = "wave-grow",
    )
    // VLC aggiorna la posizione qualche volta al secondo: fra un aggiornamento
    // e l'altro la si fa avanzare a ogni fotogramma, così la testina scorre
    // fluida invece di andare a scatti.
    val shownForWave = rememberShownPlayback(player)
    // Il tocco si registra una volta: deve saltare su chi suona adesso.
    val shownNow by androidx.compose.runtime.rememberUpdatedState(shownForWave)
    val playing = shownForWave.playing
    var smooth by remember { androidx.compose.runtime.mutableLongStateOf(position) }
    LaunchedEffect(position, playing) {
        smooth = position
        if (!playing) return@LaunchedEffect
        var start = -1L
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                if (start < 0) start = now
                smooth = (position + (now - start) / 1_000_000).coerceAtMost(duration.coerceAtLeast(position))
            }
        }
    }
    val progress = if (duration > 0) (smooth.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Canvas(
        modifier
            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
            .pointerInput(duration) {
                detectTapGestures { offset -> if (duration > 0) shownNow.seekTo(offset.x / size.width) }
            },
    ) {
        val step = 7.dp.toPx().let { kotlin.math.round(it) }
        val r = 1.4.dp.toPx()
        val baseline = size.height * 0.74f
        val up = size.height * 0.74f - r
        val down = size.height * 0.26f - r
        val columns = (size.width / step).toInt()
        val startX = (size.width - (columns - 1) * step) / 2f
        val headX = startX - step / 2f + progress * columns * step
        val data = bins
        for (c in 0 until columns) {
            val x = startX + c * step
            val v = if (data == null) 0f else {
                // Si campiona il valore più alto fra quelli che cadono nella colonna.
                val from = (c.toFloat() / columns * data.size).toInt()
                val to = (((c + 1).toFloat() / columns) * data.size).toInt().coerceAtLeast(from + 1).coerceAtMost(data.size)
                var m = 0f
                for (i in from until to) m = maxOf(m, data[i])
                m * grow
            }
            // La colonna sotto la testina sfuma dallo spento all'acceso man mano
            // che la testina la attraversa.
            val lit = ((headX - (x - step / 2f)) / step).coerceIn(0f, 1f)
            val color = colors.ink.copy(alpha = 0.18f + 0.67f * lit)
            // Sopra: dal basso verso l'alto, almeno un punto anche nel silenzio.
            val upDots = (v * up / step).toInt().coerceAtLeast(1)
            for (d in 0 until upDots) drawCircle(color, r, Offset(x, baseline - d * step))
            // Sotto: il riflesso, più corto e più tenue.
            val downDots = (v * down / step).toInt()
            for (d in 1..downDots) {
                drawCircle(color.copy(alpha = color.alpha * (0.45f - 0.3f * d / (downDots + 1))), r, Offset(x, baseline + d * step))
            }
        }
        // La testina: una linea d'accento che scorre continua sopra le colonne.
        if (duration > 0) {
            drawLine(
                colors.accent,
                Offset(headX, baseline - up),
                Offset(headX, baseline + down * 0.6f),
                strokeWidth = 2.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
    }
}


/**
 * La copertina a tutto schermo, sfocata appena — si riconosce, ma non fa
 * concorrenza al titolo — velata e sfumata nel fondo in alto e in basso.
 */
@Composable
private fun ArtworkWash(track: Track?, backdrop: Color) {
    val image by rememberArtwork(track, 640)
    val bitmap = image ?: return
    Image(
        bitmap,
        null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxSize()
            .blur(22.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Rectangle),
    )
    Box(
        Modifier.fillMaxSize().drawWithContent {
            drawRect(backdrop.copy(alpha = 0.45f))
            drawRect(
                Brush.verticalGradient(
                    0f to backdrop,
                    0.18f to Color.Transparent,
                    0.55f to Color.Transparent,
                    0.78f to backdrop,
                    1f to backdrop,
                ),
            )
        },
    )
}
