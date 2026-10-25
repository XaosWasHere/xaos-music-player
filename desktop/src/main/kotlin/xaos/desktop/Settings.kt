package xaos.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import xaos.desktop.i18n.t

/** Lo sfondo del player a schermo intero: le stesse scelte del telefono. */
@Serializable
enum class FullscreenBackground(private val labelIt: String) {
    /** Le onde di tutto il brano, alla SoundCloud, che si accendono man mano. */
    WAVEFORM("ONDE"),
    ARTWORK("COPERTINA"),
    OFF("SPENTA");

    val label: String get() = t(labelIt)
}

/**
 * Come arrivano al telefono i brani in streaming con Xaos Beam. "Alta" e
 * "Leggera" convertono i file pesanti (FLAC, WAV) in AAC: a orecchio quasi
 * uguali, e da dieci a venti volte più leggeri sulla rete.
 */
@Serializable
enum class BeamQuality(private val labelIt: String, val kbps: Int) {
    /** Il file così com'è. */
    ORIGINAL("ORIGINALE", 0),
    /** La copia MP3 se c'è, altrimenti AAC a 256 kbit/s; MP3 e AAC restano come sono. */
    HIGH("ALTA", 256),
    /** AAC a 128 kbit/s per tutto ciò che pesa di più. */
    LIGHT("LEGGERA", 128);

    val label: String get() = t(labelIt)
}

/** L'equalizzatore di VLC: dieci bande e un preamplificatore, in dB (±20). */
@Serializable
data class EqualizerSettings(
    val enabled: Boolean = false,
    /** Il preset da cui si è partiti, se non è stato ritoccato a mano. */
    val preset: String? = null,
    val preamp: Float = 0f,
    val bands: List<Float> = List(10) { 0f },
)

/**
 * Il tema scelto dall'utente, sopra quello chiaro o scuro. Ogni colore è un
 * ARGB; null lascia quello del tema di base. Da questi pochi colori si ricavano
 * tutti gli altri (testo secondario, bordi, pallini…), così la tavolozza resta
 * coerente qualunque cosa si scelga.
 */
@Serializable
data class CustomTheme(
    val enabled: Boolean = false,
    val background: Long? = null,
    /** Il secondo colore dello sfondo: se c'è, lo sfondo è una sfumatura. */
    val background2: Long? = null,
    val panels: Long? = null,
    val ink: Long? = null,
    val accent: Long? = null,
    val dots: Boolean = true,
) {
    /**
     * Gli stessi colori scritti sempre allo stesso modo, come interi ARGB con
     * segno: 0xFF000000 e -16777216 sono lo stesso nero, e confrontando il
     * tema del PC con quello del telefono non devono sembrare diversi.
     */
    fun normalized(): CustomTheme {
        fun n(v: Long?) = v?.toInt()?.toLong()
        return copy(background = n(background), background2 = n(background2), panels = n(panels), ink = n(ink), accent = n(accent))
    }
}

/**
 * Un tema salvato con un nome, da riapplicare quando si vuole. I preset si
 * sincronizzano col telefono; il tema in uso invece no, si trasferisce a mano.
 */
@Serializable
data class ThemePreset(
    val id: String,
    val name: String,
    val theme: CustomTheme,
) {
    fun normalized(): ThemePreset = copy(theme = theme.normalized())
}

/** Un telefono (o un PC) abbinato a Xaos Beam: la chiave è quella che manda a ogni richiesta. */
@Serializable
data class BeamDevice(
    val name: String,
    val token: String,
    val pairedAt: Long,
    /**
     * Un dispositivo mio: comanda questo PC e ci sposta l'ascolto. Uno di
     * qualcun altro ascolta la libreria e basta. I telefoni abbinati prima
     * della 1.7 restano miei.
     */
    val mine: Boolean = true,
    /** L'id Beam del PC, se è un PC: lo stesso che sta in [BeamRemote.id]. */
    val pcId: String? = null,
)

/** Un altro PC con Xaos di cui si ascolta la libreria, con la chiave che ha dato a questo. */
@Serializable
data class BeamRemote(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val token: String,
    /** Mio: la sua libreria entra nella mia e preferiti e playlist restano allineati. */
    val mine: Boolean,
    val pairedAt: Long,
    /** Si è chiesto a lui di confermare che è mio: lo diventa quando accetta. */
    val requestedMine: Boolean = false,
)

/** Come si ordinano i brani nella schermata Brani. */
@Serializable
enum class SongSort { LIBRARY, TITLE, ARTIST, ALBUM, DURATION }

@Serializable
data class SettingsData(
    /** Vecchio campo a cartella singola: letto solo per migrare le impostazioni. */
    val libraryRoot: String? = null,
    val libraryRoots: List<String> = emptyList(),
    val dark: Boolean = true,
    val volume: Int = 80,
    /** Al telefono va la copia MP3 quando la libreria ne ha una. */
    val preferMp3OnPhone: Boolean = true,
    /** Dove finiscono i brani sul telefono. */
    val phoneFolder: String = DEFAULT_PHONE_FOLDER,
    /** I brani tolti dalla sincronizzazione: le spunte si ricordano. */
    val syncExcluded: Set<String> = emptySet(),
    val equalizer: EqualizerSettings = EqualizerSettings(),
    /** Il dispositivo d'uscita audio; null = quello predefinito di Windows. */
    val outputDevice: String? = null,
    val fullscreenBackground: FullscreenBackground = FullscreenBackground.WAVEFORM,
    /** Dove finiscono i brani scaricati; null = "Xaos" dentro la prima cartella della libreria. */
    val downloadFolder: String? = null,
    /** Dove finiscono i brani importati dal telefono; null = "Dal telefono" nella prima cartella. */
    val importFolder: String? = null,
    /** I brani del telefono da non importare: le spunte si ricordano anche qui. */
    val importExcluded: Set<String> = emptySet(),
    /** Ingrandimento di tutta l'interfaccia, testo compreso. */
    val uiScale: Float = 1.1f,
    val customTheme: CustomTheme = CustomTheme(),
    val themePresets: List<ThemePreset> = emptyList(),
    val songSort: SongSort = SongSort.TITLE,
    val songSortDescending: Boolean = false,
    /** Il "riduci a icona" della finestra la trasforma nel miniplayer. */
    val minimizeToMini: Boolean = false,
    /** Il miniplayer mostra il testo al posto della copertina. */
    val miniShowsLyrics: Boolean = false,
    /** Dove era stato lasciato il miniplayer (angolo in alto a sinistra); null = in basso a destra. */
    val miniX: Float? = null,
    val miniY: Float? = null,
    /** All'avvio i brani senza testo lo cercano su LRCLIB, e lo ricevono se la durata coincide. */
    val autoLyrics: Boolean = true,
    /** La lingua dell'app ("it", "en", "ja"); null = quella di Windows. */
    val language: String? = null,
    /** Xaos Beam: la libreria si ascolta dal telefono, in streaming sulla rete di casa. */
    val beamEnabled: Boolean = false,
    /** I telefoni abbinati a Beam, ciascuno con la sua chiave. */
    val beamDevices: List<BeamDevice> = emptyList(),
    /** Gli altri PC abbinati, di cui questo ascolta la libreria. */
    val beamRemotes: List<BeamRemote> = emptyList(),
    /** L'identità di questo PC per Beam: il telefono lo ritrova anche se cambia indirizzo. */
    val beamServerId: String? = null,
    /** La qualità dello streaming di Beam: più bassa, meno rete. */
    val beamQuality: BeamQuality = BeamQuality.HIGH,
) {
    /** Le cartelle da scansionare, compresa quella del vecchio formato. */
    val roots: List<String> get() = libraryRoots.ifEmpty { listOfNotNull(libraryRoot) }

    val effectiveDownloadFolder: String?
        get() = downloadFolder ?: roots.firstOrNull()?.let { File(it, "Xaos").path }

    val effectiveImportFolder: String?
        get() = importFolder ?: roots.firstOrNull()?.let { File(it, "Dal telefono").path }

    companion object {
        const val DEFAULT_PHONE_FOLDER = "/sdcard/Music/Xaos"
    }
}

/**
 * Le preferenze dell'app, in un file JSON nella cartella dell'utente
 * (`~/.xaos`), accanto all'indice della libreria.
 */
class Settings(private val file: File) {

    // coerceInputValues: un valore che non esiste più (lo sfondo "animata",
    // per esempio) torna al predefinito invece di far perdere tutte le impostazioni.
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true; coerceInputValues = true }

    private val _data = MutableStateFlow(read())
    val data: StateFlow<SettingsData> = _data.asStateFlow()

    /**
     * Cambia le impostazioni: l'app si aggiorna subito, il file si scrive poco
     * dopo, in background e una volta sola anche se le modifiche sono tante
     * (per esempio trascinando un colore nella tavolozza).
     */
    @Synchronized
    fun update(transform: (SettingsData) -> SettingsData) {
        val next = transform(_data.value)
        if (next == _data.value) return
        _data.value = next
        if (!writePending) {
            writePending = true
            writer.schedule({
                synchronized(this) { writePending = false }
                runCatching {
                    file.parentFile?.mkdirs()
                    val tmp = File(file.path + ".tmp")
                    tmp.writeText(json.encodeToString(_data.value))
                    java.nio.file.Files.move(
                        tmp.toPath(), file.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    )
                }
            }, 300, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
    }

    private var writePending = false
    private val writer = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
        // Non daemon: un salvataggio in coda deve finire anche se l'app si sta chiudendo.
        Thread(r, "xaos-settings")
    }

    /** Scrive subito quello che è in coda: da chiamare prima di uscire. */
    fun flush() {
        writer.shutdown()
        writer.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS)
    }

    fun setRoots(roots: List<String>) = update { it.copy(libraryRoots = roots.distinct(), libraryRoot = null) }

    private fun read(): SettingsData = runCatching {
        json.decodeFromString<SettingsData>(file.readText())
    }.getOrElse {
        // Primo avvio: la cartella Musica dell'utente, se c'è.
        val music = File(System.getProperty("user.home"), "Music")
        SettingsData(libraryRoots = listOfNotNull(music.takeIf { it.isDirectory }?.path))
    }

    companion object {
        /**
         * Dove stanno impostazioni, indice e dati dell'utente. XAOS_HOME serve
         * solo a chi sviluppa: un'istanza di prova con dati suoi, che non tocca
         * quelli veri né il telefono.
         */
        val appDir: File = System.getenv("XAOS_HOME")?.let(::File) ?: File(System.getProperty("user.home"), ".xaos")

        /** Un'istanza di prova (XAOS_HOME) non si collega al telefono. */
        val isTestInstance: Boolean = System.getenv("XAOS_HOME") != null
    }
}
