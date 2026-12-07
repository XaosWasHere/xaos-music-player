package xaos.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import xaos.desktop.library.Library
import xaos.desktop.library.ScanState
import xaos.desktop.library.UserData
import xaos.desktop.sync.DataSync
import xaos.desktop.system.MediaBridge
import xaos.desktop.system.TaskbarButtons
import xaos.desktop.system.SingleInstance
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import xaos.desktop.ui.MiniPlayerCard
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.foundation.layout.padding
import xaos.desktop.online.YtDlp
import xaos.desktop.player.Player
import xaos.desktop.sync.PhoneSync
import xaos.desktop.theme.XaosTheme
import xaos.desktop.ui.XaosDesktopApp
import xaos.desktop.i18n.I18n
import xaos.desktop.i18n.Language
import xaos.desktop.i18n.t
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager

fun main(args: Array<String>) {
    // I file aperti con Xaos (doppio clic su un tema .xtheme).
    val files = args.map(::File).filter { it.extension.equals(xaos.desktop.theme.XTheme.EXTENSION, ignoreCase = true) }
    // Una sola copia alla volta: una seconda passa i file alla prima e si chiude.
    if (!Settings.isTestInstance && !SingleInstance.acquire()) {
        SingleInstance.activateExisting(files)
        return
    }
    runApp(files)
}

private fun runApp(openFiles: List<File>) = application {
    remember { StartupLog.mark("main") }
    val settings = remember { Settings(File(Settings.appDir, "settings.json")) }
    // La lingua va scelta prima di comporre qualunque cosa.
    remember { I18n.language = Language.of(settings.data.value.language) ?: Language.system() }
    // v2: l'indice registra anche quali brani hanno un testo. Cambiando nome si
    // rilegge tutto una volta sola; il vecchio file non serve più.
    val library = remember {
        File(Settings.appDir, "library.json").delete()
        Library(File(Settings.appDir, "library-v2.json"))
    }
    val player = remember { Player().also { it.setVolume(settings.data.value.volume) } }
    val scope = rememberCoroutineScope()
    val phone = remember { PhoneSync(scope).also { if (!Settings.isTestInstance) it.startWatching() } }
    val ytdlp = remember { YtDlp(scope) }
    // Preferiti, playlist e ascolti del PC; gli ascolti li registra il player.
    val userData = remember {
        UserData(File(Settings.appDir, "userdata.json")).also { data ->
            player.onListened = { track, at -> data.recordPlay(track, at) }
        }
    }
    val dataSync = remember { DataSync(scope, phone, userData, File(Settings.appDir, "sync"), settings) }
    // Dove si era rimasti: alla riapertura la coda torna, in pausa al punto giusto.
    val playbackMemory = remember { xaos.desktop.player.PlaybackMemory(File(Settings.appDir, "playback.json"), player, scope) }
    val beam = remember {
        xaos.desktop.beam.BeamServer(
            settings, library, player, scope, userData,
            phonePathOf = { file -> phone.remotePathOf(settings.data.value.roots.map(::File), file) },
            // Lo stesso ffmpeg dei download converte i brani pesanti per lo streaming.
            ffmpeg = { ytdlp.tools.value.second },
        )
    }
    // Xaos Beam fra PC: le librerie degli altri PC abbinati.
    val beamClient = remember { xaos.desktop.beam.BeamClient(settings, library, player, userData, beam, scope) }
    val prefs by settings.data.collectAsState()
    // La stessa icona dell'app Android: barra del titolo e barra delle applicazioni.
    val appIcon = remember {
        val bytes = Thread.currentThread().contextClassLoader
            .getResourceAsStream("xaos.png")!!
            .use { it.readAllBytes() }
        BitmapPainter(bytes.decodeToImageBitmap())
    }

    // Il motore audio parte dopo la finestra, su un thread suo: caricare VLC
    // può richiedere qualche secondo e l'app non deve aspettarlo per aprirsi.
    LaunchedEffect(Unit) {
        StartupLog.mark("finestra composta")
        player.start(appResourcesDir?.let { File(it, "vlc") })
        player.engine.collect { if (it != xaos.desktop.player.Player.Engine.Starting) StartupLog.mark("motore audio: $it (${player.vlcPath})") }
    }

    // Le impostazioni si applicano man mano che cambiano, e una volta all'avvio.
    LaunchedEffect(prefs.roots) {
        library.load(prefs.roots.map { File(it) }.filter { it.isDirectory })
        playbackMemory.restore(library.snapshot.value)
        library.snapshot.value.let { snap ->
            StartupLog.mark("libreria letta: ${snap.tracks.size} brani, ${snap.albums.size} album, ${snap.duplicates.sumOf { it.copies.size }} doppioni nascosti")
        }
    }
    LaunchedEffect(prefs.equalizer) {
        player.applyEqualizer(prefs.equalizer.enabled, prefs.equalizer.preamp, prefs.equalizer.bands)
    }
    LaunchedEffect(prefs.outputDevice) { player.setOutputDevice(prefs.outputDevice) }
    LaunchedEffect(prefs.language) { I18n.language = Language.of(prefs.language) ?: Language.system() }
    // Xaos Beam: il server si apre e si chiude con l'interruttore.
    LaunchedEffect(prefs.beamEnabled) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (prefs.beamEnabled) beam.start() else beam.stop()
            if (prefs.beamEnabled) beamClient.start() else beamClient.stop()
        }
    }
    LaunchedEffect(prefs.phoneFolder) { phone.remoteRoot = prefs.phoneFolder }
    LaunchedEffect(prefs.effectiveImportFolder, prefs.roots) {
        phone.importFolder = prefs.effectiveImportFolder?.let(::File)
        phone.libraryRoots = prefs.roots.map(::File)
    }
    DataEffects(settings, library, phone, userData, dataSync)

    // I testi per tutta la libreria, da LRCLIB, quando la libreria è letta.
    val libraryLyrics = remember {
        xaos.desktop.online.LibraryLyrics(
            scope,
            // Il brano che suona e quello dopo: VLC li ha aperti o sta per aprirli.
            isBusy = { t -> (listOfNotNull(player.current.value) + player.upNext.value.take(1)).any { it.path == t.path } },
        ) { paths ->
            scope.launch { library.reread(paths) }
        }
    }
    val lyricsSnapshot by library.snapshot.collectAsState()
    val lyricsScan by library.scan.collectAsState()
    LaunchedEffect(lyricsSnapshot, lyricsScan, prefs.autoLyrics) {
        when {
            Settings.isTestInstance -> Unit
            !prefs.autoLyrics -> libraryLyrics.stop()
            lyricsScan == ScanState.Idle && lyricsSnapshot.tracks.isNotEmpty() -> libraryLyrics.request(lyricsSnapshot.tracks)
        }
    }

    val windowState = rememberWindowState(size = DpSize(1320.dp, 860.dp))
    var fullscreen by remember { mutableStateOf(System.getenv("XAOS_START") == "FULLSCREEN") }
    // XAOS_START=MINI apre direttamente il miniplayer: serve solo per provarlo.
    var mini by remember { mutableStateOf(System.getenv("XAOS_START") == "MINI") }
    var mediaBridge by remember { mutableStateOf<MediaBridge?>(null) }
    // L'animazione d'avvio, tranne quando si parte dal miniplayer.
    var intro by remember { mutableStateOf(!mini) }
    val mainWindow = remember { arrayOfNulls<java.awt.Window>(1) }
    /**
     * Il miniplayer non è una finestra in più: è Xaos che si rimpicciolisce.
     * La finestra principale si nasconde (sparisce anche dalla barra delle
     * applicazioni) e resta solo la card; tornando indietro riappare com'era.
     */
    fun expandFromMini() {
        mini = false
        windowState.isMinimized = false
        mainWindow[0]?.let { it.toFront(); it.requestFocus() }
    }
    // Con l'impostazione scelta, "riduci a icona" diventa "riduci a miniplayer".
    // Su Windows la richiesta si ferma prima (TaskbarButtons); qui si passa
    // solo per le riduzioni che non la fanno, come Win+D.
    LaunchedEffect(windowState.isMinimized) {
        if (windowState.isMinimized && settings.data.value.minimizeToMini && !fullscreen) {
            // Prima la finestra si nasconde, poi torna "non ridotta" mentre è
            // già invisibile: al contrario la si vedrebbe riaprirsi un attimo
            // prima del miniplayer.
            mini = true
            kotlinx.coroutines.withTimeoutOrNull(1_000) {
                while (mainWindow[0]?.isVisible == true) kotlinx.coroutines.delay(16)
            }
            windowState.isMinimized = false
        }
    }
    // Chi prova ad aprire una seconda copia ritrova questa, in primo piano.
    SingleInstance.onActivate = { expandFromMini() }
    // Un tema aperto con doppio clic: si aggiunge ai preset e si applica.
    fun openTheme(file: File) {
        xaos.desktop.theme.XTheme.read(file)?.let { xaos.desktop.ui.importTheme(settings, it) }
    }
    SingleInstance.onOpenFile = ::openTheme
    LaunchedEffect(Unit) { openFiles.forEach(::openTheme) }

    // Lo spazio fa quello che fa il pulsante play della barra: se suona il
    // telefono, il comando va a lui.
    fun togglePlayback() {
        val phone = beam.connect.activePhone.value
        if (phone != null) beam.connect.sendToPhone(phone.name, xaos.desktop.beam.BeamCommand("toggle"))
        else player.togglePlayPause()
    }

    // Il player a tutto schermo è una finestra sua (la apre XaosDesktopApp);
    // chiudendola si torna davanti alla finestra principale.
    fun setFullscreen(on: Boolean) {
        if (on == fullscreen) return
        fullscreen = on
        if (!on) mainWindow[0]?.toFront()
    }

    Window(
        onCloseRequest = {
            mediaBridge?.close()
            beam.stop()
            settings.flush()
            playbackMemory.saveNow()
            player.release()
            exitApplication()
        },
        title = "Xaos",
        icon = appIcon,
        state = windowState,
        visible = !mini,
        // F11 apre il player a schermo intero; nella sua finestra lo richiude.
        // Lo spazio è play/pausa, qualunque pulsante abbia il fuoco.
        onPreviewKeyEvent = { event ->
            if (xaos.desktop.ui.SpaceKey.handle(event, ::togglePlayback)) true
            else if (event.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && event.key == androidx.compose.ui.input.key.Key.F11) {
                setFullscreen(true); true
            } else false
        },
    ) {
        window.minimumSize = java.awt.Dimension(1000, 640)
        mainWindow[0] = window
        // I controlli nella barra delle applicazioni e nel riquadro multimediale di Windows.
        LaunchedEffect(Unit) {
            TaskbarButtons.install(window, player, scope, onMinimize = {
                // Si passa subito al miniplayer, senza che la finestra si riduca.
                val toMini = settings.data.value.minimizeToMini && !fullscreen && !mini
                if (toMini) java.awt.EventQueue.invokeLater { mini = true }
                toMini
            })
            if (!Settings.isTestInstance) mediaBridge = MediaBridge.start(appResourcesDir?.let { File(it, "media/XaosMedia.exe") }, player, scope)
        }
        // L'ingrandimento vale per tutto: testo, spazi, icone. Si ottiene
        // dichiarando allo strato di Compose uno schermo un po' più denso.
        val base = androidx.compose.ui.platform.LocalDensity.current
        val scaled = androidx.compose.ui.unit.Density(base.density * prefs.uiScale, base.fontScale)
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides scaled) {
        val activePhone by beam.connect.activePhone.collectAsState()
        XaosTheme(dark = prefs.dark, custom = prefs.customTheme) {
          androidx.compose.runtime.CompositionLocalProvider(
            xaos.desktop.ui.LocalBeam provides beam,
            xaos.desktop.ui.LocalBeamClient provides beamClient,
            xaos.desktop.online.LocalLibraryLyrics provides libraryLyrics,
            xaos.desktop.ui.LocalActivePhone provides activePhone,
          ) {
            // Tutta la finestra accetta un file .xtheme trascinato.
            xaos.desktop.ui.ThemeDropZone(settings) {
              androidx.compose.foundation.layout.Box {
                // Il primo fotogramma è solo il fondo dell'animazione d'avvio: la
                // finestra compare subito, e l'interfaccia si compone dal successivo, sotto.
                var appReady by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    androidx.compose.runtime.withFrameNanos { }
                    appReady = true
                }
                if (appReady) XaosDesktopApp(
                    settings = settings,
                    library = library,
                    player = player,
                    phone = phone,
                    ytdlp = ytdlp,
                    userData = userData,
                    dataSync = dataSync,
                    beam = beam,
                    fullscreen = fullscreen,
                    onFullscreenChange = ::setFullscreen,
                    screenBounds = { mainWindow[0]?.graphicsConfiguration?.bounds },
                    appIcon = appIcon,
                    onOpenMini = { mini = true },
                    onAddFolder = {
                        scope.launch {
                            pickFolder(prefs.roots.firstOrNull())?.let { dir ->
                                settings.setRoots(prefs.roots + dir.path)
                            }
                        }
                    },
                    onRescan = {
                        scope.launch { library.load(prefs.roots.map { File(it) }.filter { it.isDirectory }) }
                    },
                    onPickDownloadFolder = {
                        scope.launch {
                            pickFolder(prefs.effectiveDownloadFolder)?.let { dir ->
                                settings.update { it.copy(downloadFolder = dir.path) }
                            }
                        }
                    },
                    onPickImportFolder = {
                        scope.launch {
                            pickFolder(prefs.effectiveImportFolder)?.let { dir ->
                                settings.update { it.copy(importFolder = dir.path) }
                            }
                        }
                    },
                    onImport = { files ->
                        val folder = prefs.effectiveImportFolder?.let(::File) ?: return@XaosDesktopApp
                        // Come per i download: la cartella d'arrivo entra in libreria.
                        if (prefs.roots.none { folder.path.startsWith(it) }) settings.setRoots(prefs.roots + folder.path)
                        phone.importFiles(files, folder) {
                            scope.launch {
                                library.load(settings.data.value.roots.map(::File).filter { it.isDirectory })
                                phone.planImport(library.snapshot.value.tracks)
                            }
                        }
                    },
                    onDownload = { track ->
                        val folder = prefs.effectiveDownloadFolder?.let(::File) ?: return@XaosDesktopApp
                        // Se i download finiscono fuori dalla libreria, la cartella
                        // entra fra quelle scansionate: un brano scaricato che non
                        // compare da nessuna parte sarebbe un brano perso.
                        val inLibrary = prefs.roots.any { folder.path.startsWith(it) }
                        if (!inLibrary) settings.setRoots(prefs.roots + folder.path)
                        ytdlp.download(track, folder) { file ->
                            scope.launch {
                                val roots = settings.data.value.roots.map(::File).filter { it.isDirectory }
                                library.load(roots)
                                // Il testo, se LRCLIB ne ha uno con la stessa durata.
                                val added = library.snapshot.value.tracks
                                    .firstOrNull { it.path.equals(file.path, ignoreCase = true) }
                                    ?.let { xaos.desktop.online.AutoLyrics.fetchAndEmbed(it) } == true
                                if (added) library.load(roots)
                            }
                        }
                    },
                )
                // Un dispositivo che chiede di essere riconosciuto come mio: si conferma qui.
                xaos.desktop.ui.BeamOwnershipPrompt(beam)
                if (intro) xaos.desktop.ui.StartupIntro(uiReady = appReady, onFinished = { intro = false })
              }
            }
          }
        }
        }
    }

    if (mini) {
        MiniPlayerWindow(
            player = player,
            settings = settings,
            icon = appIcon,
            onExpand = ::expandFromMini,
            scope = scope,
            userData = userData,
        )
    }
}

/**
 * Il miniplayer: una finestra piccola senza bordi, sempre in primo piano, con
 * la card del brano. Compare nell'angolo in basso a destra, sopra la barra
 * delle applicazioni, e si sposta trascinandola.
 */
@androidx.compose.runtime.Composable
private fun MiniPlayerWindow(
    player: xaos.desktop.player.Player,
    settings: Settings,
    icon: BitmapPainter,
    onExpand: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
    userData: xaos.desktop.library.UserData,
) {
    val prefs by settings.data.collectAsState()
    val track by player.current.collectAsState()
    val userState by userData.state.collectAsState()
    val isFavorite = track?.let { userData.isFavorite(it, userState) } ?: false
    // La card (208 × 322) più il margine per l'ombra, da ogni lato.
    val width = (208.dp + xaos.desktop.ui.MiniShadowMargin * 2) * prefs.uiScale
    val height = (322.dp + xaos.desktop.ui.MiniShadowMargin * 2) * prefs.uiScale
    val state = rememberWindowState(
        size = DpSize(width, height),
        position = run {
            // Dove era stato lasciato, se è ancora su uno schermo (un monitor
            // staccato non deve farlo sparire); altrimenti in basso a destra.
            val saved = savedMiniPosition(prefs.miniX, prefs.miniY, width, height)
            saved ?: run {
                val area = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
                androidx.compose.ui.window.WindowPosition(
                    (area.x + area.width).dp - width - 20.dp,
                    (area.y + area.height).dp - height - 20.dp,
                )
            }
        },
    )
    // Spostandolo, la posizione si ricorda per la prossima volta.
    LaunchedEffect(state) {
        @OptIn(kotlinx.coroutines.FlowPreview::class)
        androidx.compose.runtime.snapshotFlow { state.position }
            .debounce(400)
            .collect { pos ->
                if (pos is androidx.compose.ui.window.WindowPosition.Absolute) {
                    settings.update { it.copy(miniX = pos.x.value, miniY = pos.y.value) }
                }
            }
    }
    // Chiuderlo (anche con Alt+F4) riporta a Xaos: nascosta la finestra
    // principale, chiudere questo lascerebbe l'app aperta ma invisibile.
    Window(
        onCloseRequest = onExpand,
        state = state,
        title = "Xaos",
        icon = icon,
        undecorated = true,
        onPreviewKeyEvent = { xaos.desktop.ui.SpaceKey.handle(it, player::togglePlayPause) },
        transparent = true,
        resizable = false,
        alwaysOnTop = true,
    ) {
        val base = androidx.compose.ui.platform.LocalDensity.current
        val scaled = androidx.compose.ui.unit.Density(base.density * prefs.uiScale, base.fontScale)
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides scaled) {
            XaosTheme(dark = prefs.dark, custom = prefs.customTheme) {
                // Il margine trasparente lascia spazio all'ombra della card.
                // Anche il miniplayer ha i comandi nella miniatura della barra.
                LaunchedEffect(Unit) { TaskbarButtons.install(window, player, scope) }
                WindowDraggableArea {
                    MiniPlayerCard(
                        player = player,
                        onExpand = onExpand,
                        showLyrics = prefs.miniShowsLyrics,
                        onToggleLyrics = { settings.update { it.copy(miniShowsLyrics = !it.miniShowsLyrics) } },
                        isFavorite = isFavorite,
                        onToggleFavorite = { track?.let(userData::toggleFavorite) },
                        onVolumeChange = { v -> settings.update { it.copy(volume = v) } },
                        modifier = androidx.compose.ui.Modifier.padding(xaos.desktop.ui.MiniShadowMargin),
                    )
                }
            }
        }
    }
}

/** La posizione salvata del miniplayer, se almeno metà della finestra cade su uno schermo collegato. */
private fun savedMiniPosition(x: Float?, y: Float?, width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp): androidx.compose.ui.window.WindowPosition? {
    if (x == null || y == null) return null
    val window = java.awt.Rectangle(x.toInt(), y.toInt(), width.value.toInt(), height.value.toInt())
    val visible = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { screen ->
        val overlap = screen.defaultConfiguration.bounds.intersection(window)
        !overlap.isEmpty && overlap.width * overlap.height * 2 >= window.width * window.height
    }
    return if (visible) androidx.compose.ui.window.WindowPosition(x.dp, y.dp) else null
}

/**
 * Gli effetti che seguono libreria e telefono. Stanno in una funzione a parte
 * perché cambiano spesso: così a ricomporsi è solo questa, non tutta l'app.
 */
@androidx.compose.runtime.Composable
private fun DataEffects(settings: Settings, library: Library, phone: PhoneSync, userData: UserData, dataSync: DataSync) {
    val snapshot by library.snapshot.collectAsState()
    val scanState by library.scan.collectAsState()
    val phoneState by phone.state.collectAsState()

    // Un file spostato o un doppione eliminato: preferiti e playlist lo ritrovano.
    LaunchedEffect(snapshot) { if (scanState == ScanState.Idle) userData.relink(snapshot) }

    // Preferiti, playlist e ascolti si scambiano da soli a ogni collegamento,
    // appena la libreria è letta (serve a riconoscere i brani), e di nuovo
    // dopo un aggiornamento dell'app sul telefono.
    val connected = phoneState as? xaos.desktop.sync.PhoneState.Connected
    val libraryReady = scanState == ScanState.Idle && snapshot.tracks.isNotEmpty()
    LaunchedEffect(connected?.serial, connected?.appVersionCode, connected?.appInstalled, libraryReady) {
        if (connected == null) dataSync.reset()
        else if (libraryReady) dataSync.run(library.snapshot.value, settings.data.value.roots.map(::File).filter { it.isDirectory })
    }
}

/** Il selettore di cartelle di Windows, con l'aspetto di sistema. */
private fun pickFolder(start: String?): File? {
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    val chooser = JFileChooser(start).apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        dialogTitle = t("Aggiungi una cartella di musica")
        isAcceptAllFileFilterUsed = false
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
}
