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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xaos.desktop.library.LibrarySnapshot
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import xaos.desktop.sync.AppInstall
import xaos.desktop.sync.PhoneState
import xaos.desktop.sync.PhoneSync
import xaos.desktop.sync.SyncItem
import xaos.desktop.sync.LyricsCheck
import xaos.desktop.sync.ImportPlan
import xaos.desktop.sync.ImportStatus
import xaos.desktop.sync.PhoneFile
import xaos.desktop.sync.SyncPlan
import xaos.desktop.library.Library
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.draw.rotate
import xaos.desktop.sync.SyncStatus
import xaos.desktop.sync.DataSync
import xaos.desktop.sync.DataSyncStatus
import xaos.desktop.i18n.t
import xaos.desktop.i18n.tDot
import xaos.desktop.theme.DotText
import xaos.desktop.theme.Gap
import xaos.desktop.theme.Xaos
import java.util.Locale

@Composable
fun PhoneScreen(
    phone: PhoneSync,
    dataSync: DataSync,
    snapshot: LibrarySnapshot,
    preferMp3: Boolean,
    phoneFolder: String,
    excluded: Set<String>,
    onExcludedChange: (Set<String>) -> Unit,
    onOpenSettings: () -> Unit,
    importFolder: String?,
    importExcluded: Set<String>,
    onImportExcludedChange: (Set<String>) -> Unit,
    onImport: (List<PhoneFile>) -> Unit,
    /** Il tema in uso sul PC e il chiaro/scuro, per l'anteprima nella scheda del tema. */
    deskTheme: xaos.desktop.CustomTheme,
    dark: Boolean,
) {
    val state by phone.state.collectAsState()
    val importPlan by phone.importPlan.collectAsState()
    val importStatus by phone.importStatus.collectAsState()
    var importMode by remember { mutableStateOf(false) }
    val importExpanded = remember { mutableStateListOf<String>() }
    val plan by phone.plan.collectAsState()
    val status by phone.status.collectAsState()
    val install by phone.install.collectAsState()
    var confirmInstall by remember { mutableStateOf(false) }
    val roots = snapshot.roots
    val expanded = remember { mutableStateListOf<String>() }

    // Appena il telefono c'è e la libreria è letta, si calcola cosa manca:
    // collegarlo deve bastare a vedere la situazione.
    LaunchedEffect(state, snapshot.tracks.size, preferMp3, phoneFolder) {
        if (state is PhoneState.Connected && roots.isNotEmpty() && snapshot.tracks.isNotEmpty()) {
            phone.plan(roots, snapshot.tracks, preferMp3)
        }
    }

    // Aprire l'importazione basta a vedere cosa c'è solo sul telefono.
    LaunchedEffect(state, snapshot.tracks.size, importMode) {
        if (importMode && state is PhoneState.Connected && snapshot.tracks.isNotEmpty()) {
            phone.planImport(snapshot.tracks)
        }
    }

    val pending = plan?.missing.orEmpty()
    val selected = remember(pending, excluded) { pending.filter { it.track.path !in excluded } }

    val connected = state as? PhoneState.Connected
    if (confirmInstall && connected != null) {
        ConfirmInstallDialog(
            phoneName = connected.name,
            isUpdate = connected.appInstalled,
            fromVersion = connected.appVersionName,
            toVersion = phone.bundledVersion?.second,
            apkSize = phone.bundledApk?.length(),
            onConfirm = { confirmInstall = false; phone.installApp() },
            onDismiss = { confirmInstall = false },
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Gap.screen, end = Gap.screen, bottom = Gap.screen)) {
        item {
            ScreenTitle(
                tDot("TELEFONO"),
                caption = if (importMode) t("IMPORTAZIONE VIA USB · SOLO COPIE, SUL TELEFONO NON CAMBIA NIENTE")
                else t("INVIO VIA USB · SOLO AGGIUNTE, NIENTE VIENE CANCELLATO"),
                trailing = if (state is PhoneState.Connected) {
                    { DirectionSelector(importMode) { importMode = it } }
                } else null,
            )
        }
        if (importMode && state is PhoneState.Connected) {
            importSection(
                phone = phone,
                snapshotTracks = snapshot.tracks,
                plan = importPlan,
                status = importStatus,
                folder = importFolder,
                excluded = importExcluded,
                expanded = importExpanded,
                onExcludedChange = onImportExcludedChange,
                onImport = onImport,
                onOpenSettings = onOpenSettings,
            )
        } else item {
            when (val s = state) {
                PhoneState.NoAdb -> InfoCard(
                    t("ADB NON TROVATO"),
                    t("Serve l'utilità adb di Android (platform-tools). Installala con Android Studio o scaricala da developer.android.com, poi riavvia Xaos."),
                )
                PhoneState.Disconnected -> InfoCard(
                    t("COLLEGA IL TELEFONO"),
                    t("Collegalo con il cavo USB e tieni attivo il Debug USB nelle Opzioni sviluppatore. Xaos lo riconosce da solo in un paio di secondi."),
                )
                is PhoneState.Unauthorized -> InfoCard(
                    t("CONFERMA SUL TELEFONO"),
                    t("Sul telefono è comparso \"Consentire il debug USB?\": tocca Consenti (e \"Consenti sempre da questo computer\", così non lo chiede più)."),
                )
                is PhoneState.Connected -> Column(verticalArrangement = Arrangement.spacedBy(Gap.grid)) {
                    AppCard(
                        phone = s,
                        install = install,
                        canInstall = phone.canInstallOn(s),
                        updateAvailable = phone.updateAvailable(s),
                        bundledVersionName = phone.bundledVersion?.second,
                        apkSize = phone.bundledApk?.length(),
                        onInstall = { confirmInstall = true },
                        onLaunch = phone::launchApp,
                        onDismiss = phone::dismissInstall,
                    )
                    DataSyncCard(dataSync, onSync = { dataSync.run(snapshot, roots) })
                    ThemeTransferCard(dataSync, deskTheme, dark, onTransfer = { dataSync.transferTheme(it, snapshot, roots) })
                    ConnectedPanel(
                        state = s,
                        remoteRoot = phone.remoteRoot,
                        formatLabel = if (preferMp3) t("MP3 QUANDO C'È") else t("ORIGINALE"),
                        plan = plan,
                        selected = selected,
                        status = status,
                        onSync = { phone.sync(roots, snapshot.tracks, preferMp3, selected) },
                        onCancel = phone::cancel,
                        onRefresh = { phone.plan(roots, snapshot.tracks, preferMp3) },
                        onDismiss = phone::dismissResult,
                        onOpenSettings = onOpenSettings,
                    )
                    LyricsPanel(phone)
                }
            }
        }

        if (!importMode && state is PhoneState.Connected && pending.isNotEmpty() && status !is SyncStatus.Running) {
            val byAlbum = pending
                .groupBy { (Library.collapsedParent(it.track.file)?.path ?: "") + "|" + it.track.album }
                .entries
                .sortedBy { it.value.first().track.album.lowercase() }
            val allPaths = pending.map { it.track.path }.toSet()

            item {
                SelectAllRow(
                    state = checkOf(selected.size, pending.size),
                    selectedCount = selected.size,
                    total = pending.size,
                    selectedBytes = selected.sumOf { it.size },
                    onToggle = {
                        onExcludedChange(
                            if (selected.size == pending.size) excluded + allPaths else excluded - allPaths
                        )
                    },
                )
            }
            byAlbum.forEach { (key, entries) ->
                val paths = entries.map { it.track.path }.toSet()
                val chosen = entries.count { it.track.path !in excluded }
                val isOpen = key in expanded
                item(key = key) {
                    AlbumSelectRow(
                        entries = entries,
                        check = checkOf(chosen, entries.size),
                        chosen = chosen,
                        expanded = isOpen,
                        onToggle = {
                            onExcludedChange(if (chosen == entries.size) excluded + paths else excluded - paths)
                        },
                        onExpand = { if (isOpen) expanded.remove(key) else expanded.add(key) },
                    )
                }
                if (isOpen) {
                    items(entries, key = { "t-" + it.track.path }) { item ->
                        val on = item.track.path !in excluded
                        TrackSelectRow(
                            item = item,
                            checked = on,
                            onToggle = {
                                onExcludedChange(if (on) excluded + item.track.path else excluded - item.track.path)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Le due direzioni, come i filtri a pillola del resto dell'app. */
@Composable
private fun DirectionSelector(importMode: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.buttons), verticalArrangement = Arrangement.spacedBy(Gap.buttons)) {
        PillButton(t("INVIA AL TELEFONO"), onClick = { onChange(false) }, icon = XaosIcons.Phone, filled = !importMode)
        PillButton(t("IMPORTA DAL TELEFONO"), onClick = { onChange(true) }, icon = XaosIcons.Download, filled = importMode)
    }
}

/**
 * La direzione opposta: i brani che sono solo sul telefono, da copiare sul PC.
 * Stessa lista a spunte dell'invio, raggruppata per album del telefono.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.importSection(
    phone: PhoneSync,
    snapshotTracks: List<xaos.desktop.library.Track>,
    plan: ImportPlan?,
    status: ImportStatus,
    folder: String?,
    excluded: Set<String>,
    expanded: MutableList<String>,
    onExcludedChange: (Set<String>) -> Unit,
    onImport: (List<PhoneFile>) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val files = plan?.onlyOnPhone.orEmpty()
    val chosen = files.filter { it.path !in excluded }
    item {
        ImportPanel(
            plan = plan,
            chosen = chosen,
            status = status,
            folder = folder,
            onImport = { onImport(chosen) },
            onCancel = phone::cancelImport,
            onRefresh = { phone.planImport(snapshotTracks) },
            onDismiss = phone::dismissImportResult,
            onOpenSettings = onOpenSettings,
        )
    }
    if (files.isEmpty() || status is ImportStatus.Running) return

    val byAlbum = files
        .groupBy { it.path.substringBeforeLast('/') + "|" + it.album }
        .entries
        .sortedBy { (it.value.first().album.ifBlank { it.value.first().path.substringBeforeLast('/') }).lowercase() }
    val allPaths = files.map { it.path }.toSet()
    item {
        SelectAllRow(
            state = checkOf(chosen.size, files.size),
            selectedCount = chosen.size,
            total = files.size,
            selectedBytes = chosen.sumOf { it.size },
            onToggle = {
                onExcludedChange(if (chosen.size == files.size) excluded + allPaths else excluded - allPaths)
            },
        )
    }
    byAlbum.forEach { (key, entries) ->
        val paths = entries.map { it.path }.toSet()
        val count = entries.count { it.path !in excluded }
        val isOpen = key in expanded
        item(key = "imp-$key") {
            ImportAlbumRow(
                entries = entries,
                check = checkOf(count, entries.size),
                chosen = count,
                expanded = isOpen,
                onToggle = { onExcludedChange(if (count == entries.size) excluded + paths else excluded - paths) },
                onExpand = { if (isOpen) expanded.remove(key) else expanded.add(key) },
            )
        }
        if (isOpen) {
            items(entries, key = { "impt-" + it.path }) { f ->
                val on = f.path !in excluded
                ImportTrackRow(f, on) { onExcludedChange(if (on) excluded + f.path else excluded - f.path) }
            }
        }
    }
}

@Composable
private fun ImportPanel(
    plan: ImportPlan?,
    chosen: List<PhoneFile>,
    status: ImportStatus,
    folder: String?,
    onImport: () -> Unit,
    onCancel: () -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = Xaos.colors
    Column(Modifier.fillMaxWidth().nothingCard().padding(Gap.panel), verticalArrangement = Arrangement.spacedBy(Gap.block)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(XaosIcons.Folder, null, tint = colors.ink, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(Gap.m))
            Column(Modifier.weight(1f)) {
                Text(t("SUL PC IN"), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                Text(
                    folder ?: t("Aggiungi una cartella di musica nelle impostazioni"),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.pressable(onOpenSettings),
                )
            }
        }
        Hairline()
        when {
            status is ImportStatus.Running -> Column(verticalArrangement = Arrangement.spacedBy(Gap.m)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Gap.m)) {
                    DotText("${(status.fraction * 100).toInt()}%", color = colors.ink, pitch = 5.dp)
                    Text(
                        "[${status.done}/${status.total}] · ${formatBytes(status.doneBytes)} / ${formatBytes(status.totalBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkTertiary,
                    )
                }
                DotProgressLine(status.fraction, modifier = Modifier.fillMaxWidth().height(10.dp), spacing = 6.dp, radius = 1.8.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DotSpinner(size = 16.dp)
                    Spacer(Modifier.width(Gap.icon))
                    Text(status.name, style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    PillButton(t("ANNULLA"), onClick = onCancel, icon = XaosIcons.Close)
                }
            }
            plan == null || status is ImportStatus.Planning -> Row(verticalAlignment = Alignment.CenterVertically) {
                DotSpinner(size = 22.dp)
                Spacer(Modifier.width(Gap.m))
                Text(t("CONFRONTO FRA TELEFONO E PC…"), style = MaterialTheme.typography.labelLarge, color = colors.inkSecondary)
            }
            else -> {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.xxl), verticalArrangement = Arrangement.spacedBy(Gap.l)) {
                    BigStat(chosen.size.toString(), t("DA IMPORTARE"))
                    BigStat(formatBytes(chosen.sumOf { it.size }), t("DA COPIARE"))
                    BigStat(plan.onlyOnPhone.size.toString(), t("SOLO SUL TELEFONO"))
                    BigStat(plan.phoneTotal.toString(), t("BRANI SUL TELEFONO"))
                }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.buttons), verticalArrangement = Arrangement.spacedBy(Gap.buttons)) {
                    PillButton(
                        text = when {
                            plan.onlyOnPhone.isEmpty() -> t("IL PC HA GIÀ TUTTO")
                            chosen.isEmpty() -> t("NIENTE SELEZIONATO")
                            else -> t("IMPORTA SUL PC [%d]", chosen.size)
                        },
                        onClick = onImport,
                        icon = XaosIcons.Download,
                        filled = true,
                        enabled = chosen.isNotEmpty() && folder != null,
                    )
                    PillButton(t("RICONTROLLA"), onClick = onRefresh)
                }
            }
        }
        when (status) {
            is ImportStatus.Done -> ResultLine(
                text = buildString {
                    append(if (status.cancelled) t("INTERROTTO") else t("COMPLETATO"))
                    append(" · ")
                    append(t("[%d] COPIATI SUL PC", status.copied))
                    if (status.failed > 0) append(" · " + t("[%d] NON RIUSCITI", status.failed))
                },
                onDismiss = onDismiss,
            )
            is ImportStatus.Failed -> ResultLine(t("ERRORE · %s", status.message), onDismiss)
            else -> Unit
        }
    }
}

@Composable
private fun ImportAlbumRow(
    entries: List<PhoneFile>,
    check: Check,
    chosen: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onExpand: () -> Unit,
) {
    val colors = Xaos.colors
    val first = entries.first()
    Row(
        Modifier.fillMaxWidth().hoverRow().pressable(onExpand).padding(horizontal = Gap.rowH, vertical = Gap.rowV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        XaosCheckbox(check, onToggle)
        Spacer(Modifier.width(Gap.icon))
        Column(Modifier.weight(1f)) {
            Text(
                first.album.ifBlank { first.path.substringBeforeLast('/').substringAfterLast('/') }.uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = if (check == Check.OFF) colors.inkTertiary else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                first.artist.ifBlank { t("Artista sconosciuto") },
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text("[$chosen/${entries.size}] · ${formatBytes(entries.sumOf { it.size })}", style = MaterialTheme.typography.labelMedium, color = colors.inkTertiary)
        Spacer(Modifier.width(Gap.s))
        Icon(
            XaosIcons.ChevronDown,
            if (expanded) t("Chiudi") else t("Mostra i brani"),
            tint = colors.inkSecondary,
            modifier = Modifier.size(20.dp).rotate(if (expanded) 180f else 0f),
        )
    }
}

@Composable
private fun ImportTrackRow(file: PhoneFile, checked: Boolean, onToggle: () -> Unit) {
    val colors = Xaos.colors
    Row(
        Modifier.fillMaxWidth().padding(start = CHILD_INDENT).hoverRow().pressable(onToggle).padding(horizontal = Gap.rowH, vertical = Gap.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        XaosCheckbox(if (checked) Check.ON else Check.OFF, onToggle, size = 16.dp)
        Spacer(Modifier.width(Gap.m))
        Column(Modifier.weight(1f)) {
            Text(file.title, style = MaterialTheme.typography.bodyMedium, color = if (checked) colors.ink else colors.inkTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(file.path.substringAfterLast('/'), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(formatDuration(file.durationMs), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        Spacer(Modifier.width(Gap.m))
        Text(formatBytes(file.size), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary, modifier = Modifier.width(64.dp))
    }
}

/** Le righe dei brani rientrano fin dove comincia il testo dell'album, dopo la sua casella. */
private val CHILD_INDENT = Gap.rowH + 20.dp + Gap.icon

private fun checkOf(chosen: Int, total: Int): Check = when (chosen) {
    0 -> Check.OFF
    total -> Check.ON
    else -> Check.PARTIAL
}

@Composable
private fun SelectAllRow(
    state: Check,
    selectedCount: Int,
    total: Int,
    selectedBytes: Long,
    onToggle: () -> Unit,
) {
    val colors = Xaos.colors
    Column(Modifier.padding(top = Gap.section)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Gap.rowH, vertical = Gap.rowV),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            XaosCheckbox(state, onToggle)
            Spacer(Modifier.width(Gap.icon))
            Text(
                if (state == Check.ON) t("DESELEZIONA TUTTO") else t("SELEZIONA TUTTO"),
                style = MaterialTheme.typography.labelLarge,
                color = colors.ink,
                modifier = Modifier.pressable(onToggle),
            )
            Spacer(Modifier.weight(1f))
            Text(
                t("[%d/%d] SELEZIONATI · %s", selectedCount, total, formatBytes(selectedBytes)),
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
            )
        }
        Text(
            t("Le spunte vengono ricordate: quello che togli resta escluso anche le prossime volte."),
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkTertiary,
            modifier = Modifier.padding(start = CHILD_INDENT, bottom = Gap.s),
        )
        Hairline()
        Spacer(Modifier.height(Gap.xs))
    }
}

@Composable
private fun AlbumSelectRow(
    entries: List<SyncItem>,
    check: Check,
    chosen: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onExpand: () -> Unit,
) {
    val colors = Xaos.colors
    val first = entries.first().track
    Row(
        Modifier.fillMaxWidth().hoverRow().pressable(onExpand).padding(horizontal = Gap.rowH, vertical = Gap.rowV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        XaosCheckbox(check, onToggle)
        Spacer(Modifier.width(Gap.icon))
        ArtworkImage(first, size = 38.dp, corner = 6.dp)
        Spacer(Modifier.width(Gap.m))
        Column(Modifier.weight(1f)) {
            Text(
                first.album.uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = if (check == Check.OFF) colors.inkTertiary else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(first.albumArtist, style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            "[$chosen/${entries.size}] · ${formatBytes(entries.sumOf { it.size })}",
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkTertiary,
        )
        Spacer(Modifier.width(Gap.s))
        Icon(
            XaosIcons.ChevronDown,
            if (expanded) t("Chiudi") else t("Mostra i brani"),
            tint = colors.inkSecondary,
            modifier = Modifier.size(20.dp).rotate(if (expanded) 180f else 0f),
        )
    }
}

@Composable
private fun TrackSelectRow(item: SyncItem, checked: Boolean, onToggle: () -> Unit) {
    val colors = Xaos.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = CHILD_INDENT)
            .hoverRow()
            .pressable(onToggle)
            .padding(horizontal = Gap.rowH, vertical = Gap.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        XaosCheckbox(if (checked) Check.ON else Check.OFF, onToggle, size = 16.dp)
        Spacer(Modifier.width(Gap.m))
        // Già sul telefono, ma modificato sul PC da allora: va rimandato.
        if (item.isUpdate) {
            Tag(t("AGGIORNATO"))
            Spacer(Modifier.width(Gap.s))
        }
        Text(
            item.track.title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (checked) colors.ink else colors.inkTertiary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(item.file.extension.uppercase(), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
        Spacer(Modifier.width(Gap.m))
        Text(formatBytes(item.size), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary, modifier = Modifier.width(64.dp))
    }
}

@Composable
private fun ConnectedPanel(
    state: PhoneState.Connected,
    remoteRoot: String,
    formatLabel: String,
    plan: SyncPlan?,
    selected: List<SyncItem>,
    status: SyncStatus,
    onSync: () -> Unit,
    onCancel: () -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = Xaos.colors
    Column(Modifier.fillMaxWidth().nothingCard().padding(Gap.panel), verticalArrangement = Arrangement.spacedBy(Gap.block)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(XaosIcons.Phone, null, tint = colors.ink, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(Gap.m))
            Column(Modifier.weight(1f)) {
                Text(state.name.uppercase(), style = MaterialTheme.typography.titleLarge, color = colors.ink)
                // Cartella e versione si cambiano dalle impostazioni: un clic ci porta.
                Text(
                    t("CARTELLA  %s  ·  VERSIONE  %s", remoteRoot, formatLabel),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkTertiary,
                    modifier = Modifier.pressable(onOpenSettings),
                )
            }
            AccentDot(size = 8.dp)
            Spacer(Modifier.width(Gap.s))
            Text(t("COLLEGATO"), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
        }

        Hairline()

        when {
            status is SyncStatus.Running -> RunningView(status, onCancel)
            plan == null || status is SyncStatus.Planning -> Row(verticalAlignment = Alignment.CenterVertically) {
                DotSpinner(size = 22.dp)
                Spacer(Modifier.width(Gap.m))
                Text(t("CONFRONTO CON LA LIBRERIA DEL TELEFONO…"), style = MaterialTheme.typography.labelLarge, color = colors.inkSecondary)
            }
            else -> PlanView(plan, selected, onSync, onRefresh)
        }

        when (status) {
            is SyncStatus.Done -> ResultLine(
                text = buildString {
                    append(if (status.cancelled) t("INTERROTTO") else t("COMPLETATO"))
                    append(" · ")
                    append(t("[%d] INVIATI", status.sent))
                    if (status.failed > 0) append(" · " + t("[%d] NON RIUSCITI", status.failed))
                },
                onDismiss = onDismiss,
            )
            is SyncStatus.Failed -> ResultLine(t("ERRORE · %s", status.message), onDismiss)
            else -> Unit
        }
    }
}

@Composable
private fun PlanView(plan: SyncPlan, selected: List<SyncItem>, onSync: () -> Unit, onRefresh: () -> Unit) {
    val colors = Xaos.colors
    val bytes = selected.sumOf { it.size }
    val fits = plan.freeBytes == null || bytes < plan.freeBytes - SyncPlan.SPACE_MARGIN
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.xxl), verticalArrangement = Arrangement.spacedBy(Gap.l)) {
        BigStat(selected.size.toString(), t("DA INVIARE"))
        BigStat(formatBytes(bytes), t("DA COPIARE"))
        BigStat(plan.alreadyThere.toString(), t("GIÀ SUL TELEFONO"))
        plan.freeBytes?.let { BigStat(formatBytes(it), t("SPAZIO LIBERO")) }
    }
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.buttons), verticalArrangement = Arrangement.spacedBy(Gap.buttons)) {
        PillButton(
            text = when {
                plan.missing.isEmpty() -> t("TUTTO SINCRONIZZATO")
                selected.isEmpty() -> t("NIENTE SELEZIONATO")
                else -> t("SINCRONIZZA [%d]", selected.size)
            },
            onClick = onSync,
            icon = XaosIcons.Sync,
            filled = true,
            enabled = selected.isNotEmpty() && fits,
        )
        PillButton(t("RICONTROLLA"), onClick = onRefresh)
        if (!fits) {
            Text(
                t("NON C'È ABBASTANZA SPAZIO SUL TELEFONO"),
                style = MaterialTheme.typography.labelMedium,
                color = colors.accentInk,
            )
        }
    }
}

@Composable
private fun RunningView(status: SyncStatus.Running, onCancel: () -> Unit) {
    val colors = Xaos.colors
    Column(verticalArrangement = Arrangement.spacedBy(Gap.m)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Gap.m)) {
            DotText("${(status.fraction * 100).toInt()}%", color = colors.ink, pitch = 5.dp)
            Text(
                "[${status.doneFiles}/${status.totalFiles}] · ${formatBytes(status.doneBytes)} / ${formatBytes(status.totalBytes)}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
            )
        }
        DotProgressLine(status.fraction, modifier = Modifier.fillMaxWidth().height(10.dp), spacing = 6.dp, radius = 1.8.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            DotSpinner(size = 16.dp)
            Spacer(Modifier.width(Gap.icon))
            Text(status.currentName, style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            PillButton(t("ANNULLA"), onClick = onCancel, icon = XaosIcons.Close)
        }
    }
}

@Composable
private fun BigStat(value: String, label: String) {
    val colors = Xaos.colors
    Column(verticalArrangement = Arrangement.spacedBy(Gap.s)) {
        DotText(value, color = colors.ink, pitch = 4.dp)
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
    }
}

@Composable
private fun ResultLine(text: String, onDismiss: () -> Unit) {
    val colors = Xaos.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        AccentDot(size = 6.dp)
        Spacer(Modifier.width(Gap.s))
        Text(text, style = MaterialTheme.typography.labelLarge, color = colors.ink, modifier = Modifier.weight(1f))
        Icon(XaosIcons.Close, t("Chiudi"), tint = colors.inkTertiary, modifier = Modifier.size(16.dp).pressable(onDismiss))
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    val colors = Xaos.colors
    Column(Modifier.fillMaxWidth().nothingCard().padding(Gap.panel), verticalArrangement = Arrangement.spacedBy(Gap.block)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccentDot(size = 7.dp, color = colors.track)
            Spacer(Modifier.width(Gap.s))
            Text(title, style = MaterialTheme.typography.labelLarge, color = colors.ink)
        }
        Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
    }
}

/**
 * Lo stato di Xaos per Android sul telefono: se manca, la proposta di
 * installarlo. Chi usa già un altro player può ignorarla e sincronizzare lo
 * stesso: i brani finiscono in Musica, e qualunque app li vede.
 */
@Composable
private fun AppCard(
    phone: PhoneState.Connected,
    install: AppInstall,
    canInstall: Boolean,
    updateAvailable: Boolean,
    bundledVersionName: String?,
    apkSize: Long?,
    onInstall: () -> Unit,
    onLaunch: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Xaos.colors
    val justInstalled = install is AppInstall.Done
    val busyOrFailed = install is AppInstall.Installing || install is AppInstall.Failed
    if (phone.appInstalled && !justInstalled && !updateAvailable && !busyOrFailed) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Gap.xs), verticalAlignment = Alignment.CenterVertically) {
            AccentDot(size = 6.dp)
            Spacer(Modifier.width(Gap.s))
            Text(
                t("XAOS PER ANDROID INSTALLATO SUL TELEFONO") + (phone.appVersionName?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary,
                modifier = Modifier.weight(1f),
            )
            PillButton(t("APRI SUL TELEFONO"), onClick = onLaunch, icon = XaosIcons.Phone)
        }
        return
    }
    val isUpdate = phone.appInstalled
    Row(
        Modifier.fillMaxWidth().nothingCard().padding(Gap.panel),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Gap.s)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag(
                    when {
                        justInstalled && isUpdate -> t("AGGIORNATO")
                        justInstalled -> t("INSTALLATO")
                        isUpdate -> t("AGGIORNAMENTO DISPONIBILE")
                        else -> t("NON INSTALLATO")
                    }
                )
                Spacer(Modifier.width(Gap.s))
                Text(t("XAOS PER ANDROID"), style = MaterialTheme.typography.labelLarge, color = colors.ink)
            }
            Text(
                text = when {
                    justInstalled && isUpdate -> t("Il telefono ha ora la versione %s. Playlist e preferiti sono rimasti.", bundledVersionName.orEmpty())
                    justInstalled -> t("Pronto: aprilo sul telefono per dargli l'accesso alla musica.")
                    isUpdate && install !is AppInstall.Failed -> t(
                        "Sul telefono c'è la %s, qui la %s. L'aggiornamento mantiene playlist, preferiti e impostazioni del telefono.",
                        phone.appVersionName ?: t("versione precedente"),
                        bundledVersionName.orEmpty(),
                    )
                    install is AppInstall.Failed -> t("Non è andata: %s", install.message)
                    !canInstall && apkSize == null -> t("Questa versione di Xaos desktop non include l'app per il telefono.")
                    !canInstall -> t("L'app inclusa è per processori arm64, il telefono è %s.", phone.abi)
                    else -> t("Sul telefono non c'è. Puoi installarlo da qui, oppure continuare con il player che usi già: i brani sincronizzati li vede qualunque app.")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
            )
        }
        Spacer(Modifier.width(Gap.l))
        when {
            install is AppInstall.Installing -> Row(verticalAlignment = Alignment.CenterVertically) {
                DotSpinner(size = 20.dp)
                Spacer(Modifier.width(Gap.icon))
                Text(t("INSTALLAZIONE…"), style = MaterialTheme.typography.labelLarge, color = colors.inkSecondary)
            }
            justInstalled -> androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.buttons), verticalArrangement = Arrangement.spacedBy(Gap.buttons)) {
                PillButton(t("APRI SUL TELEFONO"), onClick = onLaunch, icon = XaosIcons.Phone, filled = true)
                PillButton("OK", onClick = onDismiss)
            }
            canInstall -> PillButton(
                text = when {
                    install is AppInstall.Failed -> t("RIPROVA")
                    isUpdate -> t("AGGIORNA XAOS")
                    else -> t("INSTALLA XAOS")
                },
                onClick = onInstall,
                icon = XaosIcons.Download,
                filled = true,
            )
        }
    }
}

@Composable
private fun ConfirmInstallDialog(
    phoneName: String,
    isUpdate: Boolean,
    fromVersion: String?,
    toVersion: String?,
    apkSize: Long?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Xaos.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                if (isUpdate) t("Aggiornare Xaos sul telefono?") else t("Installare Xaos sul telefono?"),
                style = MaterialTheme.typography.titleLarge,
                color = colors.ink,
            )
        },
        text = {
            val sizeNote = apkSize?.let { " (${formatBytes(it)})" } ?: ""
            Text(
                if (isUpdate) {
                    t(
                        "Xaos su %s passa dalla %s alla %s%s. Playlist, preferiti e impostazioni restano come sono.",
                        phoneName, fromVersion ?: t("versione installata"), toVersion.orEmpty(), sizeNote,
                    )
                } else {
                    t(
                        "Xaos Music Player per Android verrà installato su %s%s. Non tocca le altre app né la musica già presente.",
                        phoneName, sizeNote,
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
            )
        },
        confirmButton = { PillButton(if (isUpdate) t("AGGIORNA") else t("INSTALLA"), onClick = onConfirm, filled = true) },
        dismissButton = { PillButton(t("ANNULLA"), onClick = onDismiss) },
    )
}

/**
 * Preferiti, playlist e ascolti: si scambiano da soli appena il telefono è
 * collegato; il bottone serve a rifarlo subito dopo una modifica.
 */
@Composable
private fun DataSyncCard(dataSync: DataSync, onSync: () -> Unit) {
    val colors = Xaos.colors
    val status by dataSync.status.collectAsState()
    Row(Modifier.fillMaxWidth().nothingCard().padding(Gap.panel), verticalAlignment = Alignment.CenterVertically) {
        Icon(XaosIcons.Favorite, null, tint = colors.ink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Gap.m))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Gap.xs)) {
            Text(t("PREFERITI · PLAYLIST · ASCOLTI"), style = MaterialTheme.typography.labelLarge, color = colors.ink)
            when (val st = status) {
                DataSyncStatus.Idle -> Text(t("Si scambiano nei due sensi a ogni collegamento."), style = MaterialTheme.typography.bodySmall, color = colors.inkTertiary)
                DataSyncStatus.NoApp -> Text(t("Serve Xaos anche sul telefono: installalo qui sopra."), style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
                DataSyncStatus.NeedsAppUpdate -> Text(
                    t("L'app sul telefono è troppo vecchia per scambiare questi dati: aggiornala qui sopra (restano tutti)."),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.accentInk,
                )
                is DataSyncStatus.Running -> Row(verticalAlignment = Alignment.CenterVertically) {
                    DotSpinner(size = 12.dp)
                    Spacer(Modifier.width(Gap.s))
                    Text(st.step, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                }
                is DataSyncStatus.Done -> {
                    val r = st.report
                    val time = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                        .format(java.time.Instant.ofEpochMilli(st.at).atZone(java.time.ZoneId.systemDefault()))
                    Text(
                        if (r.nothingChanged) t("ALLINEATI ALLE %s · [%d] PLAYLIST IN COMUNE", time, r.playlists)
                        else buildList {
                            if (r.favoritesToPc > 0) add(t("+%d PREFERITI SUL PC", r.favoritesToPc))
                            if (r.favoritesToPhone > 0) add(t("+%d SUL TELEFONO", r.favoritesToPhone))
                            if (r.favoritesRemoved > 0) add(t("%d TOLTI", r.favoritesRemoved))
                            if (r.playsToPc > 0) add(t("%d ASCOLTI → PC", r.playsToPc))
                            if (r.playsToPhone > 0) add(t("%d → TELEFONO", r.playsToPhone))
                            if (r.themeToPc) add(t("TEMA DAL TELEFONO"))
                            if (r.themeToPhone) add(t("TEMA AL TELEFONO"))
                            if (r.presetsChanged) add(t("PRESET AGGIORNATI"))
                            add(t("[%d] PLAYLIST", r.playlists))
                        }.joinToString(" · ", prefix = t("SINCRONIZZATI ALLE %s", time) + " · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkSecondary,
                    )
                    if (r.unmatched > 0) {
                        Text(
                            t("%d preferiti riguardano brani che ci sono solo da una parte: restano dove sono.", r.unmatched),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkTertiary,
                        )
                    }
                }
                is DataSyncStatus.Failed -> Text(t("NON RIUSCITO · %s", st.message), style = MaterialTheme.typography.labelSmall, color = colors.accentInk)
            }
        }
        Spacer(Modifier.width(Gap.l))
        PillButton(
            t("SINCRONIZZA ORA"),
            onClick = onSync,
            icon = XaosIcons.Sync,
            enabled = status !is DataSyncStatus.Running && status != DataSyncStatus.NeedsAppUpdate && status != DataSyncStatus.NoApp,
        )
    }
}

/**
 * Il tema in uso: il PC e il telefono tengono ciascuno il suo, e qui si sceglie
 * quale copiare sull'altro. I preset invece viaggiano da soli.
 */
@Composable
private fun ThemeTransferCard(
    dataSync: DataSync,
    deskTheme: xaos.desktop.CustomTheme,
    dark: Boolean,
    onTransfer: (xaos.desktop.sync.ThemeTransfer) -> Unit,
) {
    val colors = Xaos.colors
    val status by dataSync.status.collectAsState()
    val phoneTheme by dataSync.phoneTheme.collectAsState()
    val busy = status is DataSyncStatus.Running || status == DataSyncStatus.NeedsAppUpdate || status == DataSyncStatus.NoApp
    Row(Modifier.fillMaxWidth().nothingCard().padding(Gap.panel), verticalAlignment = Alignment.CenterVertically) {
        Icon(XaosIcons.Contrast, null, tint = colors.ink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Gap.m))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Gap.s)) {
            Text(t("TEMA"), style = MaterialTheme.typography.labelLarge, color = colors.ink)
            Text(
                t("Ognuno tiene il suo: scegli tu quale copiare sull'altro. I preset invece si sincronizzano da soli."),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Gap.l), verticalAlignment = Alignment.CenterVertically) {
                ThemeSide("PC", deskTheme, dark)
                ThemeSide(t("TELEFONO"), phoneTheme, dark)
                if (deskTheme.normalized() == phoneTheme) {
                    Text(t("UGUALI"), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary)
                }
            }
        }
        Spacer(Modifier.width(Gap.l))
        Column(verticalArrangement = Arrangement.spacedBy(Gap.s), horizontalAlignment = Alignment.End) {
            PillButton(t("PC → TELEFONO"), onClick = { onTransfer(xaos.desktop.sync.ThemeTransfer.PC_TO_PHONE) }, enabled = !busy)
            PillButton(t("TELEFONO → PC"), onClick = { onTransfer(xaos.desktop.sync.ThemeTransfer.PHONE_TO_PC) }, enabled = !busy)
        }
    }
}

@Composable
private fun ThemeSide(label: String, theme: xaos.desktop.CustomTheme?, dark: Boolean) {
    val colors = Xaos.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (theme != null) ThemePreview(theme, dark) else Box(Modifier.size(width = 46.dp, height = 30.dp), contentAlignment = Alignment.Center) {
            Text("?", style = MaterialTheme.typography.labelMedium, color = colors.inkTertiary)
        }
        Spacer(Modifier.width(Gap.s))
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.ink)
            Text(
                when {
                    theme == null -> t("Da leggere")
                    theme.enabled -> t("Personalizzato")
                    else -> t("Standard")
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
            )
        }
    }
}

/**
 * I testi aggiunti o cambiati sul PC che sul telefono mancano o sono diversi.
 * Aggiornarli tocca solo il testo dentro il file del telefono.
 */
@Composable
private fun LyricsPanel(phone: PhoneSync) {
    val colors = Xaos.colors
    val check by phone.lyrics.collectAsState()
    val deselected = remember { mutableStateListOf<String>() }

    when (val c = check) {
        LyricsCheck.Idle -> Unit
        is LyricsCheck.Checking -> Row(Modifier.padding(horizontal = Gap.xs), verticalAlignment = Alignment.CenterVertically) {
            DotSpinner(size = 16.dp)
            Spacer(Modifier.width(Gap.icon))
            Text(t("CONTROLLO DEI TESTI SUL TELEFONO  %d/%d", c.done, c.total), style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
        }
        is LyricsCheck.Updating -> Column(Modifier.fillMaxWidth().nothingCard().padding(Gap.panel), verticalArrangement = Arrangement.spacedBy(Gap.block)) {
            SectionHeader(t("AGGIORNAMENTO DEI TESTI"), count = c.total)
            DotProgressLine(c.done.toFloat() / c.total.coerceAtLeast(1), modifier = Modifier.fillMaxWidth().height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                DotSpinner(size = 14.dp)
                Spacer(Modifier.width(Gap.icon))
                Text("[${c.done}/${c.total}]  ${c.name}", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        is LyricsCheck.Updated -> Row(Modifier.fillMaxWidth().nothingCard().padding(Gap.panel), verticalAlignment = Alignment.CenterVertically) {
            AccentDot(size = 6.dp)
            Spacer(Modifier.width(Gap.s))
            Text(
                t("TESTI AGGIORNATI SUL TELEFONO · [%d]", c.ok) + if (c.failed > 0) " · " + t("[%d] NON RIUSCITI", c.failed) else "",
                style = MaterialTheme.typography.labelLarge,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            Icon(XaosIcons.Close, t("Chiudi"), tint = colors.inkTertiary, modifier = Modifier.size(16.dp).pressable(phone::dismissLyricsResult))
        }
        is LyricsCheck.Ready -> if (c.updates.isNotEmpty()) {
            val chosen = c.updates.filter { it.track.path !in deselected }
            Column(Modifier.fillMaxWidth().nothingCard().padding(Gap.panel), verticalArrangement = Arrangement.spacedBy(Gap.block)) {
                SectionHeader(t("TESTI DA AGGIORNARE SUL TELEFONO"), count = c.updates.size) {
                    PillButton(
                        t("AGGIORNA TESTI [%d]", chosen.size),
                        onClick = { phone.updateLyrics(chosen) },
                        icon = XaosIcons.Sync,
                        filled = true,
                        enabled = chosen.isNotEmpty(),
                    )
                }
                Text(
                    t("Sul PC questi brani hanno un testo che sul telefono manca o è diverso. L'aggiornamento scrive solo il testo nel file del telefono: audio, nome e cartella restano quelli."),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkTertiary,
                )
                Row(Modifier.padding(horizontal = Gap.rowH), verticalAlignment = Alignment.CenterVertically) {
                    val all = chosen.size == c.updates.size
                    XaosCheckbox(checkOf(chosen.size, c.updates.size), onClick = {
                        if (all) deselected.addAll(c.updates.map { it.track.path }) else deselected.clear()
                    }, size = 18.dp)
                    Spacer(Modifier.width(Gap.m))
                    Text(if (all) t("DESELEZIONA TUTTO") else t("SELEZIONA TUTTO"), style = MaterialTheme.typography.labelMedium, color = colors.ink)
                }
                c.updates.forEach { u ->
                    val on = u.track.path !in deselected
                    Row(
                        Modifier.fillMaxWidth().hoverRow().pressable {
                            if (on) deselected.add(u.track.path) else deselected.remove(u.track.path)
                        }.padding(horizontal = Gap.rowH, vertical = Gap.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        XaosCheckbox(if (on) Check.ON else Check.OFF, onClick = {
                            if (on) deselected.add(u.track.path) else deselected.remove(u.track.path)
                        }, size = 16.dp)
                        Spacer(Modifier.width(Gap.m))
                        ArtworkImage(u.track, size = 30.dp, corner = 5.dp)
                        Spacer(Modifier.width(Gap.icon))
                        Column(Modifier.weight(1f)) {
                            Text(u.track.title, style = MaterialTheme.typography.bodyMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(u.phonePath.substringAfterLast('/'), style = MaterialTheme.typography.labelSmall, color = colors.inkTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            if (u.missingOnPhone) t("MANCA SUL TELEFONO") else t("DIVERSO"),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary,
                        )
                    }
                }
            }
        }
    }
}

fun formatBytes(bytes: Long): String {
    val gb = bytes / 1_073_741_824.0
    return when {
        gb >= 1 -> String.format(Locale.US, "%.1f GB", gb)
        else -> String.format(Locale.US, "%d MB", bytes / 1_048_576)
    }
}
