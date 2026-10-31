package xaos.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xaos.desktop.i18n.t
import xaos.desktop.library.Lyrics
import xaos.desktop.library.TagEditor
import xaos.desktop.library.Track
import xaos.desktop.player.Player
import xaos.desktop.theme.Gap
import xaos.desktop.theme.Xaos

/** Cosa sappiamo del testo del brano: "non ancora letto" e "non c'è" sono diversi. */
sealed interface LyricsLoad {
    data object Loading : LyricsLoad
    data object Missing : LyricsLoad
    data class Ready(val lyrics: Lyrics) : LyricsLoad
}

/** Il testo di [track], riletto quando il brano cambia o viene modificato. */
@Composable
fun rememberLyrics(track: Track?): State<LyricsLoad> = produceState<LyricsLoad>(LyricsLoad.Loading, track) {
    value = LyricsLoad.Loading
    val raw = track?.let { TagEditor.readLyrics(it) }
    value = raw?.let { Lyrics.parse(it) }?.takeUnless { it.isEmpty }?.let { LyricsLoad.Ready(it) } ?: LyricsLoad.Missing
}

/**
 * Il testo che scorre con la musica.
 *
 * Con i tempi, la riga in corso è accesa e resta a un terzo dall'alto; le
 * altre si attenuano con la distanza. Un clic su una riga ci porta la
 * riproduzione. Se l'utente scorre a mano, il testo smette di seguirlo per
 * qualche secondo: rincorrerlo mentre legge sarebbe fastidioso.
 */
@Composable
fun LyricsView(
    player: Player,
    track: Track?,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    onEdit: ((Track) -> Unit)? = null,
    /** Per il miniplayer: testo piccolo e margini stretti. */
    compact: Boolean = false,
) {
    val colors = Xaos.colors
    val load by rememberLyrics(track)
    val shown = rememberShownPlayback(player)
    // Se suona il telefono, il testo segue lui; un clic su una riga lo fa saltare lì.
    val onPhone = shown.remote && track != null && track.path == shown.track?.path
    val pcPosition by player.positionMs.collectAsState()
    val position = if (onPhone) shown.positionMs else pcPosition

    when (val l = load) {
        LyricsLoad.Loading -> Box(modifier, contentAlignment = Alignment.Center) { DotSpinner(size = 20.dp) }
        LyricsLoad.Missing -> Box(modifier, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Gap.m)) {
                Text(if (track == null) t("NIENTE IN RIPRODUZIONE") else t("NESSUN TESTO"), style = MaterialTheme.typography.labelLarge, color = colors.inkSecondary)
                if (track != null && onEdit != null) {
                    Text(
                        t("Puoi cercarlo online o scriverlo tu: finisce nel file, e arriva anche sul telefono."),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                        modifier = Modifier.width(240.dp),
                    )
                    PillButton(t("AGGIUNGI IL TESTO"), onClick = { onEdit(track) }, icon = XaosIcons.Mic)
                }
            }
        }
        is LyricsLoad.Ready -> {
            val lyrics = l.lyrics
            val current = lyrics.indexAt(position)
            val list = rememberLazyListState()
            var autoScrolling by remember { mutableStateOf(false) }
            var userScrolledAt by remember { mutableLongStateOf(0L) }

            // Chi scorre la lista? Se non siamo noi, è l'utente.
            LaunchedEffect(list) {
                snapshotFlow { list.isScrollInProgress }.collect { scrolling ->
                    if (scrolling && !autoScrolling) userScrolledAt = System.currentTimeMillis()
                }
            }
            LaunchedEffect(current, track?.path) {
                if (!lyrics.synced || current < 0) return@LaunchedEffect
                if (System.currentTimeMillis() - userScrolledAt < FOLLOW_PAUSE_MS) return@LaunchedEffect
                autoScrolling = true
                val visible = list.layoutInfo.visibleItemsInfo.size.coerceAtLeast(6)
                list.animateScrollToItem((current - visible / 3).coerceAtLeast(0))
                autoScrolling = false
            }
            LaunchedEffect(track?.path) { list.scrollToItem(0) }

            val base = when {
                large -> MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 34.sp)
                compact -> MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp)
                else -> MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 24.sp)
            }
            LazyColumn(
                modifier,
                state = list,
                contentPadding = PaddingValues(top = if (compact) Gap.s else Gap.m, bottom = if (large) 160.dp else if (compact) 60.dp else 80.dp),
                verticalArrangement = Arrangement.spacedBy(if (large) Gap.m else if (compact) Gap.xs else Gap.s),
            ) {
                if (!lyrics.synced) {
                    item {
                        Text(t("TESTO NON SINCRONIZZATO"), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                    }
                }
                itemsIndexed(lyrics.lines) { i, line ->
                    LyricRow(
                        text = line.text.ifBlank { "♪" },
                        style = base,
                        state = when {
                            !lyrics.synced -> LineState.PLAIN
                            i == current -> LineState.CURRENT
                            i < current -> LineState.PAST
                            else -> LineState.FUTURE
                        },
                        onClick = if (lyrics.synced) ({ if (onPhone) shown.seekToMs(line.timeMs) else player.seekToMs(line.timeMs) }) else null,
                    )
                }
            }
        }
    }
}

private enum class LineState { CURRENT, PAST, FUTURE, PLAIN }

@Composable
private fun LyricRow(text: String, style: TextStyle, state: LineState, onClick: (() -> Unit)?) {
    val colors = Xaos.colors
    val color by animateColorAsState(
        when (state) {
            LineState.CURRENT -> colors.ink
            LineState.PLAIN -> colors.inkSecondary
            LineState.PAST -> colors.inkTertiary.copy(alpha = 0.55f)
            LineState.FUTURE -> colors.inkTertiary
        },
        label = "lyric",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.pressable(onClick) else Modifier)
            .padding(horizontal = Gap.s, vertical = Gap.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state == LineState.CURRENT) {
            AccentDot(size = 6.dp)
            Spacer(Modifier.width(Gap.s))
        }
        Text(
            text,
            style = style.copy(fontWeight = if (state == LineState.CURRENT) FontWeight.SemiBold else FontWeight.Normal),
            color = color,
        )
    }
}

/**
 * La barra laterale dei testi nella finestra normale, aperta dal microfono
 * della barra del player.
 */
@Composable
fun LyricsSidePanel(player: Player, width: Dp, onClose: () -> Unit, onEdit: (Track) -> Unit) {
    val colors = Xaos.colors
    // Il brano in riproduzione, anche quando a suonare è il telefono.
    val track = rememberShownPlayback(player).track
    Row(Modifier.width(width).fillMaxHeight()) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(colors.line))
        Column(Modifier.fillMaxSize().background(colors.sidebar).padding(start = Gap.l, end = Gap.l, top = Gap.l)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccentDot(size = 6.dp)
                Spacer(Modifier.width(Gap.s))
                Text(t("TESTO"), style = MaterialTheme.typography.labelLarge, color = colors.ink, modifier = Modifier.weight(1f))
                track?.let { tr ->
                    CircleIconButton(XaosIcons.Edit, t("Modifica il testo"), { onEdit(tr) }, size = 30.dp, outlined = false)
                }
                CircleIconButton(XaosIcons.Close, t("Chiudi"), onClose, size = 30.dp, outlined = false)
            }
            track?.let { t ->
                Spacer(Modifier.height(Gap.s))
                Text(t.title, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(xaos.desktop.library.displayName(t.artist), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(Gap.m))
            Hairline()
            LyricsView(player, track, Modifier.fillMaxSize(), onEdit = onEdit)
        }
    }
}

private const val FOLLOW_PAUSE_MS = 4_000L

/**
 * Il testo nel miniplayer, come sul telefono: il verso in corso al centro,
 * grande e acceso, con il precedente sopra e il successivo sotto, attenuati.
 * Quando il verso cambia, le righe scorrono verso l'alto. Un testo senza tempi
 * non ha un "verso in corso": lì resta la lista da scorrere.
 */
@Composable
fun MiniLyrics(player: Player, track: Track?, modifier: Modifier = Modifier) {
    val colors = Xaos.colors
    val load by rememberLyrics(track)
    val shown = rememberShownPlayback(player)
    val onPhone = shown.remote && track != null && track.path == shown.track?.path
    val pcPosition by player.positionMs.collectAsState()
    val position = if (onPhone) shown.positionMs else pcPosition
    when (val l = load) {
        LyricsLoad.Loading -> Box(modifier, contentAlignment = Alignment.Center) { DotSpinner(size = 16.dp) }
        LyricsLoad.Missing -> Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                if (track == null) t("NIENTE IN RIPRODUZIONE") else t("NESSUN TESTO"),
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
            )
        }
        is LyricsLoad.Ready -> {
            val lyrics = l.lyrics
            if (!lyrics.synced) {
                LyricsView(player, track, modifier, compact = true)
                return
            }
            val index = lyrics.indexAt(position)
            androidx.compose.animation.AnimatedContent(
                targetState = index,
                modifier = modifier,
                transitionSpec = {
                    val up = targetState > initialState
                    (androidx.compose.animation.slideInVertically(tween(360)) { h -> if (up) h / 3 else -h / 3 } +
                        androidx.compose.animation.fadeIn(tween(360))) togetherWith
                        (androidx.compose.animation.slideOutVertically(tween(360)) { h -> if (up) -h / 3 else h / 3 } +
                            androidx.compose.animation.fadeOut(tween(260)))
                },
                label = "mini-lyrics",
            ) { i ->
                Column(
                    Modifier.fillMaxSize().padding(horizontal = Gap.xs),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Prima del primo verso: il primo è "il successivo", e al centro un segnale d'attesa.
                    val previous = lyrics.lines.getOrNull(i - 1)?.text
                    val current = lyrics.lines.getOrNull(i)?.text?.ifBlank { "♪" } ?: "♪"
                    val next = lyrics.lines.getOrNull(i + 1)?.text
                    MiniLine(previous, MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp), colors.inkTertiary)
                    Spacer(Modifier.height(Gap.s))
                    MiniLine(
                        current,
                        MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
                        colors.ink,
                        maxLines = 4,
                        minFontSize = 11.sp,
                    )
                    Spacer(Modifier.height(Gap.s))
                    MiniLine(next, MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp), colors.inkTertiary)
                }
            }
        }
    }
}

/**
 * Un verso del miniplayer. Lo spazio in altezza è fisso ([maxLines] righe
 * alla dimensione piena): se il verso non ci entra, il testo si rimpicciolisce
 * a piccoli passi (fino a [minFontSize]) e nello stesso spazio ci stanno più
 * righe. I puntini restano solo per i versi davvero enormi.
 */
@Composable
private fun MiniLine(
    text: String?,
    style: TextStyle,
    color: androidx.compose.ui.graphics.Color,
    maxLines: Int = 3,
    minFontSize: androidx.compose.ui.unit.TextUnit = 9.sp,
) {
    val shown = text?.takeIf { it.isNotBlank() } ?: ""
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val widthPx = constraints.maxWidth
        // Lo stesso stile che userà Text (font del tema compreso), o la misura mente.
        val full = androidx.compose.material3.LocalTextStyle.current.merge(style)
        val (fitted, lines) = remember(shown, full, widthPx, maxLines) {
            val ratio = full.lineHeight.value / full.fontSize.value
            val budget = maxLines * full.lineHeight.value
            var s = full
            var allowed = maxLines
            while (true) {
                allowed = (budget / s.lineHeight.value).toInt().coerceAtLeast(1)
                val next = s.fontSize.value - 0.5f
                if (next < minFontSize.value) break
                // Senza limite di righe: si conta quante ne servirebbero davvero.
                val result = measurer.measure(
                    shown,
                    s,
                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = widthPx),
                )
                if (result.lineCount <= allowed && !result.didOverflowWidth) break
                s = s.copy(fontSize = next.sp, lineHeight = (next * ratio).sp)
            }
            s to allowed
        }
        Text(
            shown,
            style = fitted,
            color = color,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
