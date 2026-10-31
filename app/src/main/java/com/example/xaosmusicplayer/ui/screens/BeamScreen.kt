package com.example.xaosmusicplayer.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.xaosmusicplayer.beam.Beam
import com.example.xaosmusicplayer.i18n.t
import com.example.xaosmusicplayer.ui.components.AccentDot
import com.example.xaosmusicplayer.ui.components.Hairline
import com.example.xaosmusicplayer.ui.components.PillButton
import com.example.xaosmusicplayer.ui.components.SectionHeader
import com.example.xaosmusicplayer.ui.icons.XaosIcons
import com.example.xaosmusicplayer.ui.theme.Xaos
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.xaosmusicplayer.ui.theme.Gap

/**
 * Xaos Beam sul telefono: l'interruttore, i PC abbinati e quelli trovati in
 * rete. Toccando un PC si scrive il PIN che lui mostra nelle impostazioni e
 * si sceglie se è tuo: la musica dei PC tuoi compare nella libreria del
 * telefono, quella dei PC di altri si sfoglia a parte.
 */
@Composable
fun BeamScreen(onBack: () -> Unit, onBrowse: (String, String) -> Unit, modifier: Modifier = Modifier) {
    val colors = Xaos.colors
    val enabled by Beam.enabled.collectAsState()
    val pairings by Beam.pairings.collectAsState()
    val statuses by Beam.statuses.collectAsState()
    val refused by Beam.refused.collectAsState()
    val found by Beam.found.collectAsState()
    val scanning by Beam.scanning.collectAsState()
    var pinFor by remember { mutableStateOf<Beam.Server?>(null) }
    var askAddress by remember { mutableStateOf(false) }

    // Finché la schermata è aperta, i PC in rete si cercano di continuo.
    LaunchedEffect(enabled) {
        while (enabled) {
            Beam.scan()
            delay(SCAN_EVERY_MS)
        }
    }

    Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
        ScreenHeader(title = "XAOS BEAM", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Gap.screen),
            verticalArrangement = Arrangement.spacedBy(Gap.s),
        ) {
            Row(Modifier.padding(top = Gap.m), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (enabled) t("ACCESO") else t("SPENTO"), style = MaterialTheme.typography.labelLarge, color = colors.ink)
                    Text(
                        t("Ascolta in streaming la musica dei tuoi PC, e di quelli di altri, sulla rete di casa e senza copiarla sul telefono."),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                    )
                }
                Spacer(Modifier.width(Gap.m))
                Switch(checked = enabled, onCheckedChange = Beam::setEnabled, colors = beamSwitchColors())
            }

            if (enabled) {
                if (pairings.isNotEmpty()) {
                    Spacer(Modifier.height(Gap.s))
                    SectionHeader(t("PC ABBINATI"), count = pairings.size)
                    Hairline()
                    Text(
                        t("MIO: puoi comandarlo e passargli la musica, e i suoi brani compaiono nella libreria. DI ALTRI: puoi ascoltarne la musica, ma nessuno comanda l'altro e i suoi brani restano a parte."),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                    )
                }
                pairings.forEach { p ->
                    val status = statuses[p.id] ?: Beam.Status.Connecting
                    DeviceLine(
                        name = p.name,
                        detail = when {
                            p.requestedMine -> t("IN ATTESA DI CONFERMA SUL PC")
                            p.id in refused -> t("IL PC HA RIFIUTATO")
                            else -> statusText(status) + " · ${p.host}:${p.port}"
                        },
                        live = status is Beam.Status.Connected,
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Gap.inline),
                        verticalArrangement = Arrangement.spacedBy(Gap.inline),
                    ) {
                        // Diventare tuo lo conferma il PC; tornare di altri vale subito.
                        PillButton(t("MIO"), onClick = { if (!p.mine && !p.requestedMine) Beam.requestMine(p.id) }, filled = p.mine)
                        PillButton(t("DI ALTRI"), onClick = { if (p.mine || p.requestedMine) Beam.releaseMine(p.id) }, filled = !p.mine && !p.requestedMine)
                        if (!p.mine) PillButton(t("SFOGLIA"), onClick = { onBrowse(p.id, p.name) }, icon = XaosIcons.Library)
                        PillButton(t("DIMENTICA"), onClick = { Beam.forget(p.id) })
                    }
                    if (status == Beam.Status.Revoked) {
                        Text(
                            t("Il PC ha tolto questo telefono dall'elenco: toccalo qui sotto e scrivi il PIN per abbinarlo di nuovo."),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary,
                        )
                    }
                }
                if (pairings.isNotEmpty()) {
                    PillButton(t("AGGIORNA"), onClick = Beam::refresh, icon = XaosIcons.Sync)
                }

                val paired = pairings.filter { statuses[it.id] != Beam.Status.Revoked }.map { it.id }.toSet()
                val others = found.filter { it.id !in paired }
                Spacer(Modifier.height(Gap.s))
                SectionHeader(t("PC IN RETE"), count = others.size) {
                    if (scanning) Text(t("RICERCA…"), style = MaterialTheme.typography.labelMedium, color = colors.inkTertiary)
                }
                Hairline()
                if (others.isEmpty()) {
                    Text(
                        if (pairings.isEmpty()) t("Nessun PC trovato. Su Xaos per PC: Impostazioni → Xaos Beam, accendilo. PC e telefono devono stare sulla stessa rete Wi-Fi.")
                        else t("Nessun altro PC in rete."),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                    )
                }
                others.forEach { server ->
                    DeviceLine(
                        name = server.name,
                        detail = t("%s:%d · TOCCA PER ABBINARE", server.host, server.port),
                        live = false,
                        onClick = { pinFor = server },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Gap.inline)) {
                    PillButton(t("CERCA"), onClick = Beam::scan, icon = XaosIcons.Search)
                    PillButton(t("INSERISCI INDIRIZZO"), onClick = { askAddress = true })
                }
                Text(
                    t("I brani dei tuoi PC compaiono nella libreria insieme a quelli del telefono, con lo stesso aspetto: si cercano, si mettono in coda e nelle playlist. Quelli che il telefono ha già suonano dalla copia locale."),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }
            Spacer(Modifier.height(Gap.section))
        }
    }

    pinFor?.let { server ->
        PinDialog(server = server, onDismiss = { pinFor = null })
    }
    if (askAddress) {
        AddressDialog(
            onDismiss = { askAddress = false },
            onFound = { askAddress = false; pinFor = it },
        )
    }
}

@Composable
private fun DeviceLine(name: String, detail: String, live: Boolean, onClick: (() -> Unit)? = null) {
    val colors = Xaos.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = Gap.row, horizontal = Gap.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(18.dp)) { AccentDot(size = 8.dp, color = if (live) colors.accent else colors.line) }
        Icon(XaosIcons.Computer, contentDescription = null, tint = colors.inkSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Gap.m))
        Column(Modifier.weight(1f)) {
            Text(name.uppercase(), style = MaterialTheme.typography.labelLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.inkTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PinDialog(server: Beam.Server, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var mine by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val ready = pin.length == PIN_LENGTH && !busy
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Xaos.colors.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text(t("ABBINA %s", server.name.uppercase()), style = MaterialTheme.typography.titleLarge, color = Xaos.colors.ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Gap.m)) {
                Text(
                    t("Scrivi il PIN che vedi sul PC, in Impostazioni → Xaos Beam."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Xaos.colors.inkSecondary,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { v -> pin = v.filter(Char::isDigit).take(PIN_LENGTH); error = null },
                    singleLine = true,
                    label = { Text("PIN") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    textStyle = MaterialTheme.typography.headlineSmall,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    colors = beamFieldColors(),
                )
                Text(t("DI CHI È?"), style = MaterialTheme.typography.labelMedium, color = Xaos.colors.inkSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(Gap.inline)) {
                    PillButton(t("MIO"), onClick = { mine = true }, filled = mine)
                    PillButton(t("DI ALTRI"), onClick = { mine = false }, filled = !mine)
                }
                Text(
                    if (mine) t("È un tuo PC: dopo la conferma sul PC i suoi brani compariranno nella libreria e potrai comandarlo.")
                    else t("È il PC di qualcun altro: potrai ascoltarne la musica, ma nessuno comanderà l'altro e i suoi brani resteranno a parte."),
                    style = MaterialTheme.typography.bodySmall,
                    color = Xaos.colors.inkTertiary,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = ready,
                onClick = {
                    busy = true
                    scope.launch {
                        Beam.pair(server, pin, mine)
                            .onSuccess { onDismiss() }
                            .onFailure { error = it.message ?: t("abbinamento non riuscito"); busy = false }
                    }
                },
            ) {
                Text(
                    if (busy) "…" else t("ABBINA"),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (ready) Xaos.colors.accentInk else Xaos.colors.inkSecondary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(t("ANNULLA"), style = MaterialTheme.typography.titleMedium, color = Xaos.colors.inkSecondary)
            }
        },
    )
}

@Composable
private fun AddressDialog(onDismiss: () -> Unit, onFound: (Beam.Server) -> Unit) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Xaos.colors.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text(t("INDIRIZZO DEL PC"), style = MaterialTheme.typography.titleLarge, color = Xaos.colors.ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Gap.m)) {
                Text(
                    t("Se il PC non compare da solo: l'indirizzo è nelle sue impostazioni, sotto Xaos Beam."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Xaos.colors.inkSecondary,
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it.trim(); error = null },
                    singleLine = true,
                    label = { Text("192.168.1.10:47810") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    colors = beamFieldColors(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = address.isNotBlank() && !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        Beam.serverAt(address)
                            .onSuccess(onFound)
                            .onFailure { error = it.message ?: t("PC non raggiungibile"); busy = false }
                    }
                },
            ) {
                Text(if (busy) "…" else t("AVANTI"), style = MaterialTheme.typography.titleMedium, color = Xaos.colors.accentInk)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(t("ANNULLA"), style = MaterialTheme.typography.titleMedium, color = Xaos.colors.inkSecondary)
            }
        },
    )
}

/** Un PC chiede se questo telefono è suo: si conferma o si rifiuta. */
@Composable
fun BeamOwnershipDialog(pcName: String, onAnswer: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        containerColor = Xaos.colors.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text(pcName.uppercase(), style = MaterialTheme.typography.titleLarge, color = Xaos.colors.ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Gap.m)) {
                Text(
                    t("Questo PC chiede di riconoscere questo telefono come tuo. Se il PC è davvero tuo, conferma: potrete comandarvi a vicenda e la sua musica entrerà nella libreria del telefono."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Xaos.colors.inkSecondary,
                )
                Text(
                    t("Se non lo riconosci, rifiuta: resterà un PC di altri, che può solo ascoltare la tua musica."),
                    style = MaterialTheme.typography.bodySmall,
                    color = Xaos.colors.inkTertiary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onAnswer(true) }) {
                Text(t("CONFERMA"), style = MaterialTheme.typography.titleMedium, color = Xaos.colors.accentInk)
            }
        },
        dismissButton = {
            TextButton(onClick = { onAnswer(false) }) {
                Text(t("RIFIUTA"), style = MaterialTheme.typography.titleMedium, color = Xaos.colors.inkSecondary)
            }
        },
    )
}

/** Lo stato di Beam in poche parole, per le impostazioni e per questa schermata. */
fun statusText(status: Beam.Status): String = when (status) {
    Beam.Status.Off -> t("SPENTO")
    Beam.Status.NotPaired -> t("NESSUN PC ABBINATO")
    Beam.Status.Connecting -> t("COLLEGAMENTO…")
    is Beam.Status.Connected -> t("COLLEGATO · %d BRANI", status.trackCount)
    Beam.Status.Unreachable -> t("PC NON RAGGIUNGIBILE")
    Beam.Status.Revoked -> t("DA ABBINARE DI NUOVO")
}

@Composable
fun beamSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Xaos.colors.onAccent,
    checkedTrackColor = Xaos.colors.accent,
    checkedBorderColor = Xaos.colors.accent,
    uncheckedThumbColor = Xaos.colors.inkTertiary,
    uncheckedTrackColor = Xaos.colors.card,
    uncheckedBorderColor = Xaos.colors.line,
)

@Composable
private fun beamFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Xaos.colors.ink,
    unfocusedTextColor = Xaos.colors.ink,
    focusedBorderColor = Xaos.colors.accent,
    unfocusedBorderColor = Xaos.colors.line,
    cursorColor = Xaos.colors.accentInk,
)

private const val PIN_LENGTH = 6
private const val SCAN_EVERY_MS = 6_000L
