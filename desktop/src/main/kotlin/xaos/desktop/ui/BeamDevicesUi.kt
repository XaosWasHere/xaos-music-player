package xaos.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xaos.desktop.SettingsData
import xaos.desktop.beam.BeamClient
import xaos.desktop.beam.BeamServer
import xaos.desktop.beam.FoundPc
import xaos.desktop.beam.RemoteState
import xaos.desktop.i18n.t
import xaos.desktop.theme.Gap
import xaos.desktop.theme.Xaos

/**
 * I dispositivi abbinati a Beam, telefoni e PC insieme: per ognuno si sceglie
 * se è mio o di qualcun altro, e lo si può togliere.
 */
@Composable
internal fun BeamDevicesSection(prefs: SettingsData, beam: BeamServer, active: Map<String, Long>, now: Long) {
    val colors = Xaos.colors
    val client = LocalBeamClient.current
    val states by (client?.states ?: remember { MutableStateFlow(emptyMap<String, RemoteState>()) }).collectAsState()
    val asking by beam.asking.collectAsState()
    val incoming by beam.incoming.collectAsState()
    val pcIds = prefs.beamDevices.mapNotNull { it.pcId }.toSet()
    // Un PC con un Xaos più vecchio non abbina questo a sua volta: c'è solo da questa parte.
    val onlyRemotes = prefs.beamRemotes.filter { it.id !in pcIds }
    if (prefs.beamDevices.isEmpty() && onlyRemotes.isEmpty()) return
    Hairline()
    Text(t("DISPOSITIVI ABBINATI"), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
    Text(
        t("MIO: può comandare questo PC e passargli la musica. Se è un computer, i suoi brani compaiono nella tua libreria e preferiti e playlist restano allineati. DI ALTRI: potete ascoltare l'uno la musica dell'altro, ma nessuno comanda l'altro e preferiti e playlist restano separati."),
        style = MaterialTheme.typography.labelSmall,
        color = colors.inkTertiary,
    )
    Column(Modifier.fillMaxWidth()) {
        prefs.beamDevices.forEach { device ->
            val remote = device.pcId?.let { states[it] }
            val listening = active[device.name]?.let { now - it < 45_000 } == true
            val waiting = device.name in asking || prefs.beamRemotes.any { it.id == device.pcId && it.requestedMine }
            DeviceRow(
                icon = if (device.pcId != null) XaosIcons.Computer else XaosIcons.Phone,
                name = device.name,
                status = when {
                    device.name in incoming -> t("CHIEDE DI ESSERE RICONOSCIUTO COME TUO")
                    waiting -> if (device.pcId != null) t("IN ATTESA DI CONFERMA SULL'ALTRO PC") else t("IN ATTESA DI CONFERMA SUL TELEFONO")
                    remote?.refusedMine == true -> t("L'ALTRO PC HA RIFIUTATO")
                    else -> statusOf(remote, listening)
                },
                live = listening || remote?.status == RemoteState.Status.ONLINE,
                mine = device.mine,
                onMine = { mine ->
                    val pcId = device.pcId
                    when {
                        mine == device.mine -> Unit
                        // Diventare mio lo conferma l'altro dispositivo; tornare di altri vale subito.
                        mine && pcId != null -> client?.requestMine(pcId)
                        mine -> beam.askMine(device)
                        pcId != null && client != null -> client.releaseMine(pcId)
                        else -> beam.setMine(device, false)
                    }
                },
                onForget = { beam.forget(device) },
            )
        }
        onlyRemotes.forEach { r ->
            val remote = states[r.id]
            DeviceRow(
                icon = XaosIcons.Computer,
                name = r.name,
                status = statusOf(remote, false),
                live = remote?.status == RemoteState.Status.ONLINE,
                mine = r.mine,
                // Un Xaos più vecchio non sa confermare: qui decide solo questo PC.
                onMine = { beam.setRemoteMine(r.id, it) },
                onForget = { beam.forgetRemote(r.id) },
            )
        }
    }
}

private fun statusOf(remote: RemoteState?, listening: Boolean): String = when {
    remote?.status == RemoteState.Status.ONLINE -> t("COLLEGATO · [%d] BRANI", remote.trackCount)
    remote?.status == RemoteState.Status.REVOKED -> t("RIMOSSO DALL'ALTRO PC: VA ABBINATO DI NUOVO")
    listening -> t("COLLEGATO ORA")
    remote?.status == RemoteState.Status.OFFLINE -> t("NON RAGGIUNGIBILE")
    else -> t("ABBINATO")
}

@Composable
private fun DeviceRow(
    icon: ImageVector,
    name: String,
    status: String,
    live: Boolean,
    mine: Boolean,
    onMine: (Boolean) -> Unit,
    onForget: () -> Unit,
) {
    val colors = Xaos.colors
    Row(
        Modifier.fillMaxWidth().hoverRow().padding(horizontal = Gap.rowH, vertical = Gap.rowV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(20.dp)) { AccentDot(size = 8.dp, color = if (live) colors.accent else colors.track) }
        Icon(icon, null, tint = colors.ink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Gap.m))
        Column(Modifier.weight(1f)) {
            Text(name.uppercase(), style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status, style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        }
        MineChoice(mine, onMine)
        Spacer(Modifier.width(Gap.m))
        PillButton(t("TOGLI"), onClick = onForget)
    }
}

/**
 * La richiesta di un dispositivo di essere riconosciuto come mio: si
 * conferma o si rifiuta qui, sopra a tutto.
 */
@Composable
fun BeamOwnershipPrompt(beam: BeamServer) {
    val incoming by beam.incoming.collectAsState()
    val name = incoming.firstOrNull() ?: return
    val prefs by beam.settingsData.collectAsState()
    val pc = prefs.beamDevices.firstOrNull { it.name == name }?.pcId != null
    val colors = Xaos.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f))
            .pointerInput(Unit) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(460.dp).nothingCard().padding(Gap.panel),
            verticalArrangement = Arrangement.spacedBy(Gap.block),
        ) {
            SectionHeader("XAOS BEAM")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (pc) XaosIcons.Computer else XaosIcons.Phone, null, tint = colors.ink, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(Gap.m))
                Text(name.uppercase(), style = MaterialTheme.typography.titleLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                if (pc) t("Questo computer chiede di essere riconosciuto come tuo. Se è davvero tuo, conferma: potrete comandarvi a vicenda, la sua musica entrerà nella tua libreria e preferiti e playlist resteranno allineati.")
                else t("Questo telefono chiede di essere riconosciuto come tuo. Se è davvero tuo, conferma: potrà comandare questo PC e passargli la musica."),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
            )
            Text(
                t("Se non lo riconosci, rifiuta: resterà un dispositivo di altri, che può solo ascoltare la tua musica."),
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.buttons), verticalArrangement = Arrangement.spacedBy(Gap.buttons)) {
                PillButton(t("CONFERMA"), onClick = { beam.acceptIncoming(name) }, filled = true)
                PillButton(t("RIFIUTA"), onClick = { beam.refuseIncoming(name) })
            }
        }
    }
}

/** MIO o DI ALTRI: due pillole, quella scelta piena. */
@Composable
private fun MineChoice(mine: Boolean, onChange: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(Gap.buttons)) {
        PillButton(t("MIO"), onClick = { onChange(true) }, filled = mine)
        PillButton(t("DI ALTRI"), onClick = { onChange(false) }, filled = !mine)
    }
}

/**
 * Gli altri PC con Xaos Beam acceso in questa rete, da abbinare con il PIN
 * che mostrano; se il broadcast non passa, se ne scrive l'indirizzo.
 */
@Composable
internal fun BeamPcFinder(beam: BeamServer) {
    val client = LocalBeamClient.current ?: return
    val colors = Xaos.colors
    val scope = rememberCoroutineScope()
    val found by client.found.collectAsState()
    val scanning by client.scanning.collectAsState()
    var selected by remember { mutableStateOf<FoundPc?>(null) }
    var address by remember { mutableStateOf("") }
    var addressError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { client.scan() }
    Hairline()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("PC NELLA RETE"), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, modifier = Modifier.weight(1f))
        if (scanning) {
            DotSpinner(size = 16.dp)
            Spacer(Modifier.width(Gap.s))
        }
        PillButton(t("CERCA"), onClick = client::scan, icon = XaosIcons.Sync, enabled = !scanning)
    }
    if (found.isEmpty() && !scanning) {
        Text(
            t("Non ci sono altri PC con Xaos Beam attivo su questa rete. Se un PC non compare, inserisci qui sotto il suo indirizzo: lo trovi nelle sue impostazioni di Xaos Beam."),
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkTertiary,
        )
    }
    found.forEach { pc ->
        Row(
            Modifier.fillMaxWidth().hoverRow().padding(horizontal = Gap.rowH, vertical = Gap.rowV),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(20.dp))
            Icon(XaosIcons.Computer, null, tint = colors.ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Gap.m))
            Column(Modifier.weight(1f)) {
                Text(pc.name.uppercase(), style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${pc.host}:${pc.port}", style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
            }
            if (selected?.id != pc.id) PillButton(t("ABBINA"), onClick = { selected = pc }, icon = XaosIcons.Computer)
        }
        if (selected?.id == pc.id) PairForm(pc, client) { selected = null }
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Gap.buttons)) {
        XaosTextField(
            t("INDIRIZZO DI UN ALTRO PC"),
            address,
            { address = it; addressError = null },
            modifier = Modifier.weight(1f),
            placeholder = "192.168.1.20:${BeamServer.HTTP_PORT}",
        )
        PillButton(t("TROVA"), enabled = address.isNotBlank(), onClick = {
            scope.launch {
                withContext(Dispatchers.IO) { client.pcAt(address) }
                    .onSuccess { selected = it; addressError = null }
                    .onFailure { addressError = it.message ?: t("non risponde") }
            }
        })
    }
    addressError?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.accentInk) }
    selected?.takeIf { s -> found.none { it.id == s.id } }?.let { pc -> PairForm(pc, client) { selected = null } }
}

@Composable
private fun PairForm(pc: FoundPc, client: BeamClient, onDone: () -> Unit) {
    val colors = Xaos.colors
    val scope = rememberCoroutineScope()
    var pin by remember(pc.id) { mutableStateOf("") }
    var mine by remember(pc.id) { mutableStateOf(true) }
    var busy by remember(pc.id) { mutableStateOf(false) }
    var error by remember(pc.id) { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxWidth().nothingCard().padding(Gap.card),
        verticalArrangement = Arrangement.spacedBy(Gap.block),
    ) {
        Text(t("ABBINA %s", pc.name.uppercase()), style = MaterialTheme.typography.labelLarge, color = colors.ink)
        XaosTextField(
            t("PIN"),
            pin,
            { pin = it.filter(Char::isDigit).take(6); error = null },
            placeholder = t("il PIN mostrato da quel PC in Impostazioni → Xaos Beam"),
        )
        Text(t("DI CHI È?"), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
        MineChoice(mine) { mine = it }
        Text(
            if (mine) t("È un tuo computer: dopo la conferma sull'altro PC vedrai i suoi brani nella tua libreria, preferiti e playlist resteranno allineati e potrete comandarvi a vicenda.")
            else t("È il computer di qualcun altro: potrete ascoltare l'uno la musica dell'altro, ma nessuno potrà comandare l'altro e preferiti e playlist resteranno separati."),
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkTertiary,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.buttons), verticalArrangement = Arrangement.spacedBy(Gap.buttons)) {
            PillButton(t("ABBINA"), filled = true, enabled = pin.length == 6 && !busy, onClick = {
                busy = true
                scope.launch {
                    withContext(Dispatchers.IO) { client.pair(pc, pin, mine) }
                        .onSuccess { onDone() }
                        .onFailure { error = it.message ?: t("abbinamento non riuscito") }
                    busy = false
                }
            })
            PillButton(t("ANNULLA"), onClick = onDone)
        }
        error?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.accentInk) }
    }
}
