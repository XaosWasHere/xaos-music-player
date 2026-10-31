@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package xaos.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toComposeImageBitmap
import xaos.desktop.library.LibrarySnapshot
import xaos.desktop.library.Track
import xaos.desktop.library.UserData
import xaos.desktop.library.UserDataState
import xaos.desktop.library.displayName
import xaos.desktop.i18n.t
import xaos.desktop.i18n.tDotIn
import xaos.desktop.i18n.tDot
import xaos.desktop.player.Player
import xaos.desktop.player.PlaySource
import xaos.desktop.theme.DotText
import xaos.desktop.theme.Gap
import xaos.desktop.theme.Xaos
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// ------------------------------------------------------------------ Preferiti

@Composable
fun FavoritesScreen(snapshot: LibrarySnapshot, data: UserDataState, player: Player) {
    val current by player.current.collectAsState()
    // I più recenti in cima, come sul telefono.
    val tracks = remember(snapshot, data.favorites) {
        data.favorites.asReversed().mapNotNull { snapshot.byPath[it] }.distinctBy { it.path }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Gap.screen, end = Gap.screen, bottom = Gap.screen)) {
        item {
            ScreenTitle(
                tDot("PREFERITI"),
                caption = t("[%d] BRANI · %s · SI SINCRONIZZANO COL TELEFONO", tracks.size, formatDuration(tracks.sumOf { it.durationMs })),
                trailing = if (tracks.isNotEmpty()) {
                    {
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.buttons), verticalArrangement = Arrangement.spacedBy(Gap.buttons)) {
                            PillButton(t("RIPRODUCI"), onClick = { player.play(tracks, 0, PlaySource(PlaySource.Kind.FAVORITES, "", t("Preferiti"))) }, icon = XaosIcons.Play, filled = true)
                            PillButton(t("CASUALE"), onClick = { player.play(tracks.shuffled(), 0, PlaySource(PlaySource.Kind.FAVORITES, "", t("Preferiti"))) }, icon = XaosIcons.Shuffle)
                        }
                    }
                } else null,
            )
        }
        if (tracks.isEmpty()) {
            item { EmptyHint(t("NESSUN PREFERITO"), t("Tocca il cuore accanto a un brano: lo ritrovi qui, e sul telefono.")) }
        }
        if (tracks.isNotEmpty()) item { TrackHeader(showAlbum = true) }
        itemsIndexed(tracks, key = { _, t -> t.path }) { index, track ->
            TrackRow(
                number = index + 1,
                track = track,
                isCurrent = track.path == current?.path,
                showAlbum = true,
                showArtwork = true,
                onClick = { player.play(tracks, index, PlaySource(PlaySource.Kind.FAVORITES, "", t("Preferiti"))) },
            )
        }
    }
}

// ------------------------------------------------------------------ Playlist

@Composable
fun PlaylistsScreen(snapshot: LibrarySnapshot, data: UserDataState, userData: UserData, onOpen: (String) -> Unit) {
    val colors = Xaos.colors
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog(
            title = t("Nuova playlist"),
            initial = "",
            confirm = t("CREA"),
            onConfirm = { name -> creating = false; onOpen(userData.createPlaylist(name)) },
            onDismiss = { creating = false },
        )
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Gap.screen, end = Gap.screen, bottom = Gap.screen)) {
        item {
            ScreenTitle(
                tDotIn("PLAYLIST", "sezione"),
                caption = t("[%d] PLAYLIST · SI SINCRONIZZANO COL TELEFONO", data.playlists.size),
                trailing = { PillButton(t("NUOVA PLAYLIST"), onClick = { creating = true }, icon = XaosIcons.Add, filled = true) },
            )
        }
        if (data.playlists.isEmpty()) {
            item { EmptyHint(t("NESSUNA PLAYLIST"), t("Creane una da qui, o dal menu di un brano: \"Aggiungi a playlist\".")) }
        }
        itemsIndexed(data.playlists, key = { _, p -> p.id }) { _, pl ->
            val tracks = pl.paths.mapNotNull { snapshot.byPath[it] }
            Row(
                Modifier
                    .fillMaxWidth()
                    .hoverRow()
                    .pressable { onOpen(pl.id) }
                    .padding(horizontal = Gap.rowH, vertical = Gap.rowV),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaylistCoverImage(pl, tracks.firstOrNull(), size = 48.dp, corner = 8.dp)
                Spacer(Modifier.width(Gap.icon))
                Column(Modifier.weight(1f)) {
                    Text(pl.name, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        t("[%d] BRANI · %s", tracks.size, formatDuration(tracks.sumOf { it.durationMs })),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                    )
                }
                Icon(XaosIcons.PlaylistMusic, null, tint = colors.inkTertiary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun PlaylistDetailScreen(
    id: String,
    snapshot: LibrarySnapshot,
    data: UserDataState,
    userData: UserData,
    player: Player,
    onDeleted: () -> Unit,
) {
    val colors = Xaos.colors
    val pl = data.playlists.firstOrNull { it.id == id }
    if (pl == null) {
        EmptyMessage(t("PLAYLIST NON TROVATA"))
        return
    }
    val current by player.current.collectAsState()
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    // Le voci tengono il loro indice nella playlist: i brani che mancano dal
    // PC (stanno solo sul telefono) non si vedono ma non si perdono.
    val entries = pl.paths.mapIndexedNotNull { i, p -> snapshot.byPath[p]?.let { i to it } }
    val tracks = entries.map { it.second }

    if (renaming) {
        PlaylistInfoDialog(
            name = pl.name,
            description = pl.description,
            onConfirm = { name, description -> userData.setPlaylistInfo(id, name, description); renaming = false },
            onDismiss = { renaming = false },
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            containerColor = colors.surface,
            title = { Text(t("Eliminare \"%s\"?", pl.name), style = MaterialTheme.typography.titleLarge, color = colors.ink) },
            text = {
                Text(
                    t("La playlist sparisce anche dal telefono alla prossima sincronizzazione. I brani restano dove sono."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                )
            },
            confirmButton = { PillButton(t("ELIMINA"), onClick = { deleting = false; userData.deletePlaylist(id); onDeleted() }, filled = true) },
            dismissButton = { PillButton(t("ANNULLA"), onClick = { deleting = false }) },
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Gap.screen, end = Gap.screen, bottom = Gap.screen)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = Gap.m, bottom = Gap.section), verticalAlignment = Alignment.Top) {
                // La copertina, e sotto la descrizione; un clic sulla copertina la cambia.
                Column(Modifier.width(200.dp), verticalArrangement = Arrangement.spacedBy(Gap.m)) {
                    Box(Modifier.pressable { pickImage()?.let { userData.setPlaylistCover(id, it) } }) {
                        PlaylistCoverImage(pl, tracks.firstOrNull(), size = 200.dp, corner = 20.dp)
                    }
                    if (pl.description.isNotBlank()) {
                        Text(pl.description, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                    }
                }
                Spacer(Modifier.width(Gap.xl))
                Column(Modifier.padding(top = 60.dp), verticalArrangement = Arrangement.spacedBy(Gap.s)) {
                    Tag(t("PLAYLIST"))
                    Text(pl.name, style = MaterialTheme.typography.headlineMedium, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (pl.paths.size > tracks.size) t("[%d] BRANI · %s · [%d] NON SU QUESTO PC", tracks.size, formatDuration(tracks.sumOf { it.durationMs }), pl.paths.size - tracks.size)
                        else t("[%d] BRANI · %s", tracks.size, formatDuration(tracks.sumOf { it.durationMs })),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                    )
                    Spacer(Modifier.height(Gap.xs))
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.buttons), verticalArrangement = Arrangement.spacedBy(Gap.buttons)) {
                        PillButton(t("RIPRODUCI"), onClick = { player.play(tracks, 0, PlaySource(PlaySource.Kind.PLAYLIST, pl.id, pl.name)) }, icon = XaosIcons.Play, filled = true, enabled = tracks.isNotEmpty())
                        PillButton(t("CASUALE"), onClick = { player.play(tracks.shuffled(), 0, PlaySource(PlaySource.Kind.PLAYLIST, pl.id, pl.name)) }, icon = XaosIcons.Shuffle, enabled = tracks.isNotEmpty())
                        PillButton(t("MODIFICA"), onClick = { renaming = true }, icon = XaosIcons.Edit)
                        PillButton(t("COPERTINA"), onClick = { pickImage()?.let { userData.setPlaylistCover(id, it) } }, icon = XaosIcons.Album)
                        if (pl.cover != null) PillButton(t("TOGLI COPERTINA"), onClick = { userData.setPlaylistCover(id, null) })
                        PillButton(t("ELIMINA"), onClick = { deleting = true }, icon = XaosIcons.Delete)
                    }
                }
            }
        }
        if (tracks.isEmpty()) {
            item { EmptyHint(t("PLAYLIST VUOTA"), t("Aggiungi brani dal loro menu: \"Aggiungi a playlist\".")) }
        } else {
            item { TrackHeader(showAlbum = true) }
        }
        itemsIndexed(entries, key = { i, e -> "${e.first}-${e.second.path}" }) { index, (position, track) ->
            TrackRow(
                number = index + 1,
                track = track,
                isCurrent = track.path == current?.path,
                showAlbum = true,
                showArtwork = true,
                onClick = { player.play(tracks, index, PlaySource(PlaySource.Kind.PLAYLIST, pl.id, pl.name)) },
                extraMenu = listOfNotNull(
                    Triple(XaosIcons.Close, t("TOGLI DALLA PLAYLIST")) { userData.removeFromPlaylist(id, position) },
                    entries.getOrNull(index - 1)?.let { (above, _) ->
                        Triple(XaosIcons.ArrowUp, t("SPOSTA SU")) { userData.movePlaylistItem(id, position, above) }
                    },
                    entries.getOrNull(index + 1)?.let { (below, _) ->
                        Triple(XaosIcons.ArrowDown, t("SPOSTA GIÙ")) { userData.movePlaylistItem(id, position, below) }
                    },
                ),
            )
        }
    }
}

/** La scelta della playlist in cui aggiungere [tracks], o di crearne una nuova. */
@Composable
fun AddToPlaylistDialog(tracks: List<Track>, data: UserDataState, userData: UserData, onDone: (String?) -> Unit) {
    val colors = Xaos.colors
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        containerColor = colors.surface,
        title = {
            Text(
                if (tracks.size == 1) t("Aggiungi \"%s\"", tracks.first().title) else t("Aggiungi %d brani", tracks.size),
                style = MaterialTheme.typography.titleLarge,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Gap.m)) {
                if (data.playlists.isNotEmpty()) {
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        itemsIndexed(data.playlists, key = { _, p -> p.id }) { _, pl ->
                            val has = tracks.all { t -> t.allPaths.any { it in pl.paths } }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .hoverRow()
                                    .pressable { userData.addToPlaylist(pl.id, tracks); onDone(pl.name) }
                                    .padding(horizontal = Gap.rowH, vertical = Gap.rowV),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(XaosIcons.PlaylistMusic, null, tint = colors.inkSecondary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(Gap.m))
                                Text(pl.name, style = MaterialTheme.typography.bodyMedium, color = colors.ink, modifier = Modifier.weight(1f))
                                if (has) Text(t("GIÀ PRESENTE"), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                            }
                        }
                    }
                    Hairline()
                }
                XaosTextField(t("NUOVA PLAYLIST"), name, { name = it }, placeholder = t("Nome della playlist"))
            }
        },
        confirmButton = {
            PillButton(
                t("CREA E AGGIUNGI"),
                onClick = { userData.createPlaylist(name, tracks); onDone(name.trim()) },
                filled = true,
                enabled = name.isNotBlank(),
            )
        },
        dismissButton = { PillButton(t("ANNULLA"), onClick = { onDone(null) }) },
    )
}

/**
 * La copertina di una playlist: quella scelta dall'utente se c'è, altrimenti
 * quella del primo brano.
 */
@Composable
fun PlaylistCoverImage(playlist: xaos.desktop.library.Playlist, fallback: Track?, size: androidx.compose.ui.unit.Dp, corner: androidx.compose.ui.unit.Dp) {
    val image by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, playlist.cover) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            xaos.desktop.library.PlaylistCovers.fileOf(playlist.cover)?.let { f ->
                runCatching {
                    org.jetbrains.skia.Image.makeFromEncoded(f.readBytes()).toComposeImageBitmap()
                }.getOrNull()
            }
        }
    }
    val bitmap = image
    if (bitmap == null) {
        ArtworkImage(fallback, size = size, corner = corner)
    } else {
        androidx.compose.foundation.Image(
            bitmap,
            null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(corner)),
        )
    }
}

@Composable
private fun PlaylistInfoDialog(name: String, description: String, onConfirm: (String, String) -> Unit, onDismiss: () -> Unit) {
    val colors = Xaos.colors
    var n by remember { mutableStateOf(name) }
    var d by remember { mutableStateOf(description) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text(t("Modifica playlist"), style = MaterialTheme.typography.titleLarge, color = colors.ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Gap.m)) {
                XaosTextField(t("NOME"), n, { n = it }, placeholder = t("Nome della playlist"))
                XaosTextField(t("DESCRIZIONE"), d, { d = it.take(160) }, placeholder = t("Due righe, sotto la copertina"))
                Text("${d.length}/160", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
            }
        },
        confirmButton = { PillButton(t("SALVA"), onClick = { onConfirm(n, d) }, filled = true, enabled = n.isNotBlank()) },
        dismissButton = { PillButton(t("ANNULLA"), onClick = onDismiss) },
    )
}

@Composable
private fun NameDialog(title: String, initial: String, confirm: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = Xaos.colors
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = colors.ink) },
        text = { XaosTextField(t("NOME"), name, { name = it }, placeholder = t("Nome della playlist")) },
        confirmButton = { PillButton(confirm, onClick = { onConfirm(name) }, filled = true, enabled = name.isNotBlank()) },
        dismissButton = { PillButton(t("ANNULLA"), onClick = onDismiss) },
    )
}

@Composable
private fun EmptyHint(title: String, body: String) {
    val colors = Xaos.colors
    Column(Modifier.fillMaxWidth().padding(vertical = Gap.xxl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Gap.s)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = colors.inkSecondary)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.inkTertiary)
    }
}

// ------------------------------------------------------------------ Statistiche

enum class StatsPeriod(private val italian: String) {
    MONTH("QUESTO MESE"), YEAR("QUEST'ANNO"), ALL("SEMPRE");

    val label: String get() = t(italian)
}

private data class Ranked<T>(val item: T, val plays: Int)

/**
 * I dati d'ascolto: quanto, cosa e chi. Sono la somma di PC e telefono: gli
 * ascolti fatti su uno arrivano sull'altro a ogni sincronizzazione.
 */
@Composable
fun StatsScreen(snapshot: LibrarySnapshot, data: UserDataState, userData: UserData, player: Player) {
    val colors = Xaos.colors
    var period by remember { mutableStateOf(StatsPeriod.YEAR) }
    var confirmClear by remember { mutableStateOf(false) }
    val stats = remember(snapshot, data.plays, period) { computeStats(snapshot, data, period) }
    val recent = remember(snapshot, data.plays) { recentPlays(snapshot, data) }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = colors.surface,
            title = { Text(t("Cancellare la cronologia?"), style = MaterialTheme.typography.titleLarge, color = colors.ink) },
            text = {
                Text(
                    t("Tutti gli ascolti registrati spariscono, qui e — alla prossima sincronizzazione — anche sul telefono."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                )
            },
            confirmButton = { PillButton(t("CANCELLA"), onClick = { confirmClear = false; userData.clearHistory() }, filled = true) },
            dismissButton = { PillButton(t("ANNULLA"), onClick = { confirmClear = false }) },
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Gap.screen, end = Gap.screen, bottom = Gap.screen)) {
        item {
            ScreenTitle(
                tDotIn("ASCOLTI", "sezione"),
                caption = t("PC E TELEFONO INSIEME · CONTA UN ASCOLTO DOPO 30 SECONDI"),
                trailing = {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.buttons), verticalArrangement = Arrangement.spacedBy(Gap.buttons)) {
                        StatsPeriod.entries.forEach { p ->
                            PillButton(p.label, onClick = { period = p }, filled = p == period)
                        }
                    }
                },
            )
        }
        item {
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().nothingCard().padding(Gap.panel), horizontalArrangement = Arrangement.spacedBy(Gap.xxl), verticalArrangement = Arrangement.spacedBy(Gap.l)) {
                Stat(stats.plays.toString(), t("ASCOLTI"))
                Stat(stats.minutes.toString(), t("MINUTI"))
                Stat(stats.distinctSongs.toString(), t("BRANI DIVERSI"))
                Stat(stats.distinctArtists.toString(), t("ARTISTI"))
            }
            Spacer(Modifier.height(Gap.grid))
        }
        // La cronologia: gli ultimi brani ascoltati, qualunque sia il periodo scelto.
        if (recent.isNotEmpty()) {
            item {
                val now = remember(recent) { System.currentTimeMillis() }
                RankCard(t("ASCOLTATI DI RECENTE"), Modifier.fillMaxWidth()) {
                    recent.forEach { (track, at) ->
                        HistoryRow(track, timeAgo(at, now)) {
                            player.play(listOf(track), 0, PlaySource(PlaySource.Kind.STATS, "", t("Ascoltati di recente")))
                        }
                    }
                }
                Spacer(Modifier.height(Gap.grid))
            }
        }
        if (stats.plays == 0) {
            item { EmptyHint(t("NESSUN ASCOLTO IN QUESTO PERIODO"), t("Gli ascolti si registrano da soli, qui e sul telefono.")) }
        } else {
            item {
                androidx.compose.foundation.layout.BoxWithConstraints {
                val wide = maxWidth > 820.dp
                val arrange: @Composable (@Composable () -> Unit, @Composable () -> Unit) -> Unit = { a, b ->
                    if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Gap.grid)) {
                        Box(Modifier.weight(1.3f)) { a() }
                        Box(Modifier.weight(1f)) { b() }
                    } else Column(verticalArrangement = Arrangement.spacedBy(Gap.grid)) { a(); b() }
                }
                arrange({
                    RankCard(t("BRANI PIÙ ASCOLTATI"), Modifier.fillMaxWidth()) {
                        stats.topSongs.forEachIndexed { i, r ->
                            RankRow(i, r.item.title, displayName(r.item.artist), r.plays, track = r.item) {
                                player.play(stats.topSongs.map { it.item }, i, PlaySource(PlaySource.Kind.STATS, "", t("Più ascoltati")))
                            }
                        }
                    }
                }, {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Gap.grid)) {
                        RankCard(t("ARTISTI"), Modifier.fillMaxWidth()) {
                            stats.topArtists.forEachIndexed { i, r -> RankRow(i, displayName(r.item), null, r.plays) }
                        }
                        RankCard(t("ALBUM"), Modifier.fillMaxWidth()) {
                            stats.topAlbums.forEachIndexed { i, r -> RankRow(i, displayName(r.item.first), displayName(r.item.second), r.plays, track = r.item.third) }
                        }
                        if (stats.topGenres.isNotEmpty()) {
                            RankCard(t("GENERI"), Modifier.fillMaxWidth()) {
                                stats.topGenres.forEachIndexed { i, r -> RankRow(i, r.item.uppercase(), null, r.plays) }
                            }
                        }
                    }
                })
                }
            }
            item {
                Spacer(Modifier.height(Gap.section))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        t("[%d] ASCOLTI REGISTRATI IN TUTTO", data.plays.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkTertiary,
                        modifier = Modifier.weight(1f),
                    )
                    PillButton(t("CANCELLA CRONOLOGIA"), onClick = { confirmClear = true }, icon = XaosIcons.Delete)
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    val colors = Xaos.colors
    Column(verticalArrangement = Arrangement.spacedBy(Gap.s)) {
        DotText(value, color = colors.ink, pitch = 4.dp)
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
    }
}

@Composable
private fun RankCard(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.nothingCard().padding(Gap.panel), verticalArrangement = Arrangement.spacedBy(Gap.xs)) {
        SectionHeader(title)
        // Con lo spazio fra le righe fa lo stesso stacco delle altre intestazioni.
        Spacer(Modifier.height(Gap.block - Gap.xs))
        content()
    }
}

@Composable
private fun RankRow(index: Int, title: String, subtitle: String?, plays: Int, track: Track? = null, onClick: (() -> Unit)? = null) {
    val colors = Xaos.colors
    Row(
        Modifier
            .fillMaxWidth()
            .hoverRow()
            .then(if (onClick != null) Modifier.pressable(onClick) else Modifier)
            .padding(horizontal = Gap.rowH, vertical = Gap.rowV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text((index + 1).toString().padStart(2, '0'), style = MaterialTheme.typography.labelMedium, color = if (index == 0) colors.accentInk else colors.inkTertiary, modifier = Modifier.width(30.dp))
        if (track != null) {
            ArtworkImage(track, size = 34.dp, corner = 6.dp)
            Spacer(Modifier.width(Gap.m))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("[$plays]", style = MaterialTheme.typography.labelMedium, color = colors.inkTertiary)
    }
}

/** Riga della cronologia: copertina, titolo e artista, a destra quanto tempo fa. */
@Composable
private fun HistoryRow(track: Track, ago: String, onClick: () -> Unit) {
    val colors = Xaos.colors
    Row(
        Modifier.fillMaxWidth().hoverRow().pressable(onClick).padding(horizontal = Gap.rowH, vertical = Gap.rowV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(track, size = 34.dp, corner = 6.dp)
        Spacer(Modifier.width(Gap.m))
        Column(Modifier.weight(1f)) {
            Text(track.title, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(displayName(track.artist), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Gap.m))
        Text(ago, style = MaterialTheme.typography.labelMedium, color = colors.inkTertiary)
    }
}

/**
 * Gli ultimi dieci brani ascoltati, dal più recente. Lo stesso brano
 * ascoltato più volte di fila conta una volta sola.
 */
private fun recentPlays(snapshot: LibrarySnapshot, data: UserDataState): List<Pair<Track, Long>> {
    val out = ArrayList<Pair<Track, Long>>(HISTORY_SIZE)
    var previous: String? = null
    for (play in data.plays.asReversed()) {
        val track = snapshot.byPath[play.path] ?: continue
        if (track.path == previous) continue
        previous = track.path
        out += track to play.at
        if (out.size == HISTORY_SIZE) break
    }
    return out
}

private const val HISTORY_SIZE = 10

/** "ORA", "5 MIN FA", "3 H FA", "IERI", "4 GIORNI FA", poi la data. */
private fun timeAgo(at: Long, now: Long): String {
    val minutes = (now - at) / 60_000
    val zone = ZoneId.systemDefault()
    val days = LocalDate.now(zone).toEpochDay() - Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
    return when {
        minutes < 1 -> t("ORA")
        minutes < 60 -> t("%d MIN FA", minutes)
        days == 0L -> t("%d H FA", minutes / 60)
        days == 1L -> t("IERI")
        days < 7 -> t("%d GIORNI FA", days)
        else -> java.time.format.DateTimeFormatter.ofPattern(t("dd/MM"), xaos.desktop.i18n.I18n.language.locale)
            .format(Instant.ofEpochMilli(at).atZone(zone))
    }
}

private class Stats(
    val plays: Int,
    val minutes: Long,
    val distinctSongs: Int,
    val distinctArtists: Int,
    val topSongs: List<Ranked<Track>>,
    val topArtists: List<Ranked<String>>,
    val topAlbums: List<Ranked<Triple<String, String, Track>>>,
    val topGenres: List<Ranked<String>>,
)

private fun computeStats(snapshot: LibrarySnapshot, data: UserDataState, period: StatsPeriod): Stats {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val from = when (period) {
        StatsPeriod.MONTH -> today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        StatsPeriod.YEAR -> today.withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()
        StatsPeriod.ALL -> Long.MIN_VALUE
    }
    val plays = data.plays.filter { it.at >= from && it.at <= Instant.now().toEpochMilli() + 60_000 }
    val tracks = plays.mapNotNull { snapshot.byPath[it.path] }
    fun <K> rank(keys: List<K>, n: Int = TOP) = keys.groupingBy { it }.eachCount().entries
        .sortedByDescending { it.value }.take(n).map { Ranked(it.key, it.value) }
    val byAlbum = tracks.groupBy { it.album.lowercase() }
    return Stats(
        plays = plays.size,
        minutes = tracks.sumOf { it.durationMs } / 60_000,
        distinctSongs = tracks.map { it.path }.distinct().size,
        distinctArtists = tracks.map { it.albumArtist }.distinct().size,
        topSongs = rank(tracks.map { it.path }).mapNotNull { r -> snapshot.byPath[r.item]?.let { Ranked(it, r.plays) } },
        topArtists = rank(tracks.map { it.albumArtist }),
        topAlbums = rank(tracks.map { it.album.lowercase() }, 5).mapNotNull { r ->
            val first = byAlbum[r.item]?.firstOrNull() ?: return@mapNotNull null
            Ranked(Triple(first.album, first.albumArtist, first), r.plays)
        },
        topGenres = rank(tracks.flatMap { t -> t.genre.orEmpty().split(',', ';', '/', '|').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct() }, 5),
    )
}

private const val TOP = 10
