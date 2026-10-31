package com.example.xaosmusicplayer.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.xaosmusicplayer.beam.BeamConnect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.xaosmusicplayer.data.Song
import com.example.xaosmusicplayer.i18n.t
import com.example.xaosmusicplayer.ui.components.AccentDot
import com.example.xaosmusicplayer.ui.components.Artwork
import com.example.xaosmusicplayer.ui.components.PillButton
import com.example.xaosmusicplayer.ui.icons.XaosIcons
import com.example.xaosmusicplayer.ui.theme.Xaos
import com.example.xaosmusicplayer.ui.theme.Gap

/**
 * I dispositivi, come su Spotify: cosa suona questo telefono, cosa suona il
 * PC collegato con Beam, i comandi del PC e i due spostamenti — "ascolta qui"
 * (quello che suona il PC continua sul telefono) e "manda al PC".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesSheet(
    phoneSong: Song?,
    phonePlaying: Boolean,
    pcName: String?,
    pc: BeamConnect.PcNow?,
    onDismiss: () -> Unit,
    onTakeFromPc: () -> Unit,
    onSendToPc: () -> Unit,
    onOpenBeam: () -> Unit,
    /** Apre la musica del PC di qualcun altro: id e nome. */
    onBrowse: (String, String) -> Unit = { _, _ -> },
) {
    val colors = Xaos.colors
    val pairings by com.example.xaosmusicplayer.beam.Beam.pairings.collectAsState()
    val connect by com.example.xaosmusicplayer.beam.Beam.pairing.collectAsState()
    val nows by com.example.xaosmusicplayer.beam.Beam.nows.collectAsState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Gap.screen),
            verticalArrangement = Arrangement.spacedBy(Gap.m),
        ) {
            Text(t("DISPOSITIVI"), style = MaterialTheme.typography.titleMedium, color = colors.ink)

            // Solo l'altro dispositivo: cosa suona e come spostare l'ascolto. I
            // comandi stanno già nel player, che segue il dispositivo attivo.
            if (pcName == null || pc == null) {
                Text(
                    if (pcName == null) t("Nessun PC tuo abbinato: accendi Xaos Beam e abbina il tuo PC per vederlo e comandarlo da qui.")
                    else t("%s non è raggiungibile in questo momento.", pcName),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
                PillButton("XAOS BEAM", onClick = onOpenBeam, icon = XaosIcons.Computer)
            } else {
                // Cosa ascolta si vede solo mentre suona.
                val playing = pc.playing && pc.hasTrack
                DeviceLine(
                    name = pcName.uppercase(),
                    detail = if (playing) "${pc.title} · ${pc.artist}" else t("Niente in riproduzione"),
                    live = playing,
                    artwork = pc.pcId?.takeIf { playing }?.let(BeamConnect::artworkUrl)?.let(Uri::parse),
                    icon = true,
                )
                // Un PC che non considera suo questo telefono non si comanda da qui.
                if (pc.canControl) Row(horizontalArrangement = Arrangement.spacedBy(Gap.inline)) {
                    // "Ascolta qui" non serve se qui sta già suonando qualcosa;
                    // "Manda al PC" non serve se suona già solo il PC.
                    if (pc.hasTrack && pc.queue.isNotEmpty() && !phonePlaying) {
                        PillButton(t("ASCOLTA QUI"), onClick = { onTakeFromPc(); onDismiss() }, icon = XaosIcons.Play, filled = true)
                    }
                    if (phoneSong != null && (phonePlaying || !pc.playing)) {
                        PillButton(t("ASCOLTA SUL PC"), onClick = { onSendToPc(); onDismiss() }, icon = XaosIcons.Computer)
                    }
                }
            }
            // Gli altri PC abbinati: cosa ascoltano, e la musica di quelli di altri.
            pairings.filter { it.id != connect?.id }.forEach { p ->
                val now = nows[p.id]
                val playing = now != null && now.playing && now.hasTrack
                DeviceLine(
                    name = p.name.uppercase() + if (p.mine) "" else " · " + t("DI ALTRI"),
                    detail = if (playing) "${now!!.title} · ${now.artist}" else if (now == null) t("NON RAGGIUNGIBILE") else t("Niente in riproduzione"),
                    live = playing,
                    artwork = null,
                    icon = true,
                )
                if (!p.mine) {
                    PillButton(t("SFOGLIA LA LIBRERIA"), onClick = { onBrowse(p.id, p.name); onDismiss() }, icon = XaosIcons.Library)
                }
            }
            Spacer(Modifier.height(Gap.m))
        }
    }
}

@Composable
private fun DeviceLine(name: String, detail: String, live: Boolean, artwork: Uri?, icon: Boolean = false) {
    val colors = Xaos.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(16.dp)) { AccentDot(size = 8.dp, color = if (live) colors.accent else colors.line) }
        Artwork(uri = artwork, modifier = Modifier.size(48.dp))
        Spacer(Modifier.width(Gap.m))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon) {
                    Icon(XaosIcons.Computer, null, tint = colors.inkSecondary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(Gap.xs))
                }
                Text(name, style = MaterialTheme.typography.labelLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
