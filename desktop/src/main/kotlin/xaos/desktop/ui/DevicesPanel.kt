package xaos.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import xaos.desktop.beam.BeamServer
import xaos.desktop.beam.ConnectedPhone
import xaos.desktop.beam.RemoteState
import xaos.desktop.library.Album
import xaos.desktop.library.LibrarySnapshot
import xaos.desktop.library.ScanState
import xaos.desktop.player.Player
import xaos.desktop.theme.Gap
import xaos.desktop.theme.Xaos
import xaos.desktop.i18n.t

/** Apre la libreria del PC di qualcun altro (il suo id Beam). */
val LocalOpenDeviceLibrary = compositionLocalOf<(String) -> Unit> { {} }

/**
 * Il pulsante dei dispositivi nella barra del player, come su Spotify: si
 * accende quando un dispositivo collegato con Beam sta suonando, e apre il
 * pannello per vedere cosa ascoltano tutti, comandare i propri e spostare
 * l'ascolto.
 */
@Composable
fun DevicesButton(beam: BeamServer, player: Player) {
    val phones by beam.phones.collectAsState()
    var open by remember { mutableStateOf(false) }
    val someonePlaying = phones.values.any { it.now.playing && it.now.track != null }
    Box {
        ModeButton(XaosIcons.Phone, t("Dispositivi"), someonePlaying) { open = true }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = Xaos.colors.surface,
        ) {
            DevicesPanel(beam, player) { open = false }
        }
    }
}

@Composable
private fun DevicesPanel(beam: BeamServer, player: Player, onClose: () -> Unit) {
    val colors = Xaos.colors
    val phones by beam.phones.collectAsState()
    val client = LocalBeamClient.current
    val states by (client?.states ?: remember { MutableStateFlow(emptyMap<String, RemoteState>()) }).collectAsState()
    val others by (client?.others ?: remember { MutableStateFlow(emptyMap<String, LibrarySnapshot>()) }).collectAsState()
    val prefs by beam.settingsData.collectAsState()
    val current by player.current.collectAsState()
    val pcPlaying by player.isPlaying.collectAsState()
    val openLibrary = LocalOpenDeviceLibrary.current
    // I PC abbinati che non si sono fatti vivi qui (un Xaos più vecchio, che
    // non abbina a sua volta): si vede quello che suonano dal loro stato.
    val reporting = phones.keys
    val silentPcs = prefs.beamRemotes.filter { r ->
        states[r.id]?.status == RemoteState.Status.ONLINE &&
            prefs.beamDevices.none { it.pcId == r.id && it.name in reporting }
    }
    Column(Modifier.width(380.dp).padding(Gap.card), verticalArrangement = Arrangement.spacedBy(Gap.block)) {
        SectionHeader(t("DISPOSITIVI"))
        if (phones.isEmpty() && silentPcs.isEmpty()) {
            Text(
                t("Nessun dispositivo collegato. Apri Xaos, con Xaos Beam attivo, sul telefono o su un altro PC abbinato."),
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
            )
        }
        var first = true
        phones.values.sortedWith(compareBy({ !it.mine }, { it.name.lowercase() })).forEach { phone ->
            if (!first) Hairline()
            first = false
            val pcId = prefs.beamDevices.firstOrNull { it.name == phone.name }?.pcId
            ConnectedDevice(
                phone, beam, hasPcTrack = current != null, pcPlaying = pcPlaying,
                onBrowse = pcId?.takeIf { it in others }?.let { id -> { onClose(); openLibrary(id) } },
            )
        }
        silentPcs.forEach { r ->
            if (!first) Hairline()
            first = false
            val now = states[r.id]?.now
            val playing = now?.playing == true && now.track != null
            DeviceHeader(
                name = r.name.uppercase(),
                detail = if (playing) now!!.track!!.let { "${it.title} · ${xaos.desktop.library.displayName(it.artist)}" } else t("Niente in riproduzione"),
                live = playing,
                icon = XaosIcons.Computer,
                mine = r.mine,
            )
            if (!r.mine && r.id in others) {
                PillButton(t("SFOGLIA LA LIBRERIA"), onClick = { onClose(); openLibrary(r.id) }, icon = XaosIcons.Album)
            }
        }
    }
}

@Composable
private fun ConnectedDevice(phone: ConnectedPhone, beam: BeamServer, hasPcTrack: Boolean, pcPlaying: Boolean, onBrowse: (() -> Unit)?) {
    val track = phone.now.track
    // Cosa ascolta si vede solo mentre suona: in pausa non è affar nostro.
    val playing = phone.now.playing && track != null
    DeviceHeader(
        name = phone.name.uppercase(),
        detail = if (playing) "${track!!.title} · ${xaos.desktop.library.displayName(track.artist)}" else t("Niente in riproduzione"),
        live = playing,
        icon = if (phone.pc) XaosIcons.Computer else XaosIcons.Phone,
        mine = phone.mine,
    )
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Gap.buttons),
        verticalArrangement = Arrangement.spacedBy(Gap.buttons),
    ) {
        // Un dispositivo di qualcun altro non si comanda: se ne vede solo cosa ascolta.
        if (phone.mine) {
            // Quello che suona l'altro continua qui, da dove era arrivato; se
            // qui sta già suonando qualcosa, non serve. "Manda là" non serve
            // se suona già solo l'altro.
            val hasQueue = phone.now.queue.any { it != null } || !phone.now.refs.isNullOrEmpty()
            if (track != null && hasQueue && !pcPlaying) {
                PillButton(t("ASCOLTA QUI"), onClick = { beam.connect.takeFromPhone(phone.name) }, icon = XaosIcons.Play, filled = true)
            }
            if (hasPcTrack && (pcPlaying || !phone.now.playing)) {
                PillButton(
                    if (phone.pc) t("ASCOLTA SU %s", phone.name.uppercase()) else t("ASCOLTA SUL TELEFONO"),
                    onClick = { beam.connect.transferToPhone(phone.name) },
                    icon = if (phone.pc) XaosIcons.Computer else XaosIcons.Phone,
                )
            }
        }
        if (onBrowse != null) PillButton(t("SFOGLIA LA LIBRERIA"), onClick = onBrowse, icon = XaosIcons.Album)
    }
}

@Composable
private fun DeviceHeader(name: String, detail: String, live: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector, mine: Boolean) {
    val colors = Xaos.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(18.dp)) { AccentDot(size = 8.dp, color = if (live) colors.accent else colors.track) }
        Icon(icon, null, tint = colors.inkSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Gap.m))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Gap.s)) {
                Text(name, style = MaterialTheme.typography.labelLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (!mine) Tag(t("DI ALTRI"))
            }
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ------------------------------------------------------------ PC di altri

/** La libreria del PC di qualcun altro: i suoi album, da ascoltare e basta. */
@Composable
fun DeviceLibraryScreen(id: String, onOpen: (Album) -> Unit) {
    val client = LocalBeamClient.current
    val others by (client?.others ?: remember { MutableStateFlow(emptyMap<String, LibrarySnapshot>()) }).collectAsState()
    val name = xaos.desktop.beam.RemoteMedia.endpoints[id]?.name.orEmpty()
    val snapshot = others[id] ?: LibrarySnapshot.Empty
    AlbumsScreen(
        snapshot,
        ScanState.Idle,
        title = name.uppercase(),
        caption = t("DI ALTRI") + " · " + t("[%d] BRANI · [%d] ALBUM · puoi ascoltarli da qui, ma non finiscono tra i tuoi preferiti, nelle playlist o nelle statistiche.", snapshot.tracks.size, snapshot.albums.size),
        onOpen = onOpen,
    )
}

@Composable
fun DeviceAlbumScreen(id: String, key: String, player: Player) {
    val client = LocalBeamClient.current
    val others by (client?.others ?: remember { MutableStateFlow(emptyMap<String, LibrarySnapshot>()) }).collectAsState()
    AlbumDetailScreen(
        album = others[id]?.albums?.firstOrNull { it.key == key },
        player = player,
        onOpenArtist = {},
        onEdit = {},
    )
}
