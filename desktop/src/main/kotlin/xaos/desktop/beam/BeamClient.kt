package xaos.desktop.beam

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import xaos.desktop.BeamRemote
import xaos.desktop.Settings
import xaos.desktop.library.Library
import xaos.desktop.library.LibrarySnapshot
import xaos.desktop.library.Track
import xaos.desktop.library.UserData
import xaos.desktop.player.Player
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URI
import java.util.zip.GZIPInputStream

/** Un PC con Xaos trovato in rete, non ancora abbinato. */
data class FoundPc(val id: String, val name: String, val host: String, val port: Int)

/** Come sta un PC abbinato, visto da qui. */
data class RemoteState(
    val status: Status = Status.CONNECTING,
    val trackCount: Int = 0,
    /** Cosa sta suonando lui adesso; null se non risponde. */
    val now: PcNow? = null,
    /** Lui ha rifiutato di considerare questo PC come suo. */
    val refusedMine: Boolean = false,
) {
    enum class Status { CONNECTING, ONLINE, OFFLINE, REVOKED }
}

/**
 * Xaos Beam fra PC, il lato di chi ascolta: per ogni altro PC abbinato si
 * tiene il suo catalogo (anche in un file, così all'avvio c'è subito), gli si
 * dice cosa suona questo PC e si ricevono i suoi comandi, come fa il telefono.
 *
 * I brani di un PC mio entrano nella libreria di qui; quelli di un PC di
 * qualcun altro restano a parte ([others]), si ascoltano e basta. I comandi
 * arrivano solo dai PC miei, e preferiti e playlist si allineano solo con loro.
 */
class BeamClient(
    private val settings: Settings,
    private val library: Library,
    private val player: Player,
    private val userData: UserData,
    private val server: BeamServer,
    private val scope: CoroutineScope,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val dir = File(Settings.appDir, "beam-remotes")

    private val _found = MutableStateFlow<List<FoundPc>>(emptyList())
    /** I PC trovati in rete all'ultima ricerca, esclusi questo e quelli già abbinati. */
    val found: StateFlow<List<FoundPc>> = _found.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _states = MutableStateFlow<Map<String, RemoteState>>(emptyMap())
    /** Id del PC → come sta. */
    val states: StateFlow<Map<String, RemoteState>> = _states.asStateFlow()

    private val catalogs = MutableStateFlow<Map<String, List<Track>>>(emptyMap())

    private val _others = MutableStateFlow<Map<String, LibrarySnapshot>>(emptyMap())
    /** Le librerie dei PC di qualcun altro, da sfogliare a parte. */
    val others: StateFlow<Map<String, LibrarySnapshot>> = _others.asStateFlow()

    private val jobs = HashMap<String, Job>()
    private var running = false

    init {
        server.remoteRefuses = { id -> _states.value[id]?.now?.canControl == false }
        // Gli indirizzi per player, copertine e testi.
        scope.launch {
            settings.data.map { it.beamRemotes }.distinctUntilChanged().collect { remotes ->
                RemoteMedia.endpoints = remotes.associate { r -> r.id to RemoteMedia.Endpoint(r.name, baseUrl(r), r.token, r.mine) }
                if (running) syncJobs(remotes)
            }
        }
        // I brani dei PC miei nella libreria, quelli degli altri a parte.
        scope.launch(Dispatchers.Default) {
            combine(catalogs, settings.data.map { it.beamRemotes }.distinctUntilChanged()) { cats, remotes -> cats to remotes }
                .collect { (cats, remotes) ->
                    val mine = remotes.filter { it.mine }.flatMap { cats[it.id].orEmpty() }
                    library.setRemote(mine)
                    _others.value = remotes.filter { !it.mine }.associate { it.id to LibrarySnapshot.snapshotOf(cats[it.id].orEmpty()) }
                }
        }
        // I cataloghi dell'ultima volta: la libreria li mostra subito.
        val cached = settings.data.value.beamRemotes.mapNotNull { r -> readCache(r.id)?.let { r.id to buildTracks(r.id, it.tracks) } }.toMap()
        if (cached.isNotEmpty()) catalogs.value = cached
    }

    @Synchronized
    fun start() {
        running = true
        syncJobs(settings.data.value.beamRemotes)
    }

    @Synchronized
    fun stop() {
        running = false
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        _states.value = emptyMap()
    }

    @Synchronized
    private fun syncJobs(remotes: List<BeamRemote>) {
        val ids = remotes.map { it.id }.toSet()
        (jobs.keys - ids).forEach { id ->
            jobs.remove(id)?.cancel()
            _states.value = _states.value - id
            catalogs.value = catalogs.value - id
            File(dir, "$id.json").delete()
        }
        remotes.forEach { r -> if (jobs[r.id]?.isActive != true) jobs[r.id] = scope.launch(Dispatchers.IO) { RemoteLink(r.id).run() } }
    }

    // ---------------------------------------------------------------- scoperta

    /** Cerca gli altri PC con Xaos in rete. */
    fun scan() {
        scope.launch(Dispatchers.IO) {
            val paired = settings.data.value.beamRemotes.map { it.id }.toSet()
            _found.value = discover().filter { it.id != server.serverId && it.id !in paired }
        }
    }

    /** Un PC scritto a mano (indirizzo o indirizzo:porta), quando il broadcast non passa. */
    fun pcAt(address: String): Result<FoundPc> = runCatching {
        val trimmed = address.trim().removePrefix("http://").trimEnd('/')
        val host = trimmed.substringBefore(':')
        val port = trimmed.substringAfter(':', "").toIntOrNull() ?: BeamServer.HTTP_PORT
        require(host.isNotBlank()) { xaos.desktop.i18n.t("indirizzo vuoto") }
        val info = json.decodeFromString<BeamInfo>(get(URI("http://$host:$port/beam/info"), null) ?: error(xaos.desktop.i18n.t("a quell'indirizzo non c'è Xaos")))
        if (info.app != "xaos-beam") error(xaos.desktop.i18n.t("a quell'indirizzo non c'è Xaos"))
        FoundPc(info.id, info.name, host, port)
    }

    // ---------------------------------------------------------------- mio o di altri

    /** Chiede a [id] di confermare che è mio: lo diventa quando lui accetta. */
    fun requestMine(id: String) {
        settings.update { s -> s.copy(beamRemotes = s.beamRemotes.map { if (it.id == id) it.copy(requestedMine = true) else it }) }
        setState(id) { it.copy(refusedMine = false) }
        scope.launch(Dispatchers.IO) { sendClaim(id, true) }
    }

    /** [id] torna di altri, qui e per lui: togliere permessi non chiede conferme. */
    fun releaseMine(id: String) {
        setLocalMine(id, false)
        scope.launch(Dispatchers.IO) { sendClaim(id, false) }
    }

    private fun setLocalMine(id: String, mine: Boolean) {
        val device = settings.data.value.beamDevices.firstOrNull { it.pcId == id }
        if (device != null) server.setMine(device, mine) else server.setRemoteMine(id, mine)
        settings.update { s -> s.copy(beamRemotes = s.beamRemotes.map { if (it.id == id) it.copy(requestedMine = false) else it }) }
    }

    private fun sendClaim(id: String, mine: Boolean) {
        val r = remote(id) ?: return
        runCatching { post(URI("${baseUrl(r)}/claim"), r.token, json.encodeToString(Claim(mine))) }
    }

    /** Cosa dice lui di questo PC: la conferma che aspettavamo, un rifiuto, o che non è più suo. */
    private fun followOwnership(id: String, pc: PcNow) {
        val r = remote(id) ?: return
        when {
            pc.mineState == "mine" && r.requestedMine -> setLocalMine(id, true)
            pc.mineState == "refused" && r.requestedMine -> {
                settings.update { s -> s.copy(beamRemotes = s.beamRemotes.map { if (it.id == id) it.copy(requestedMine = false) else it }) }
                setState(id) { it.copy(refusedMine = true) }
            }
            pc.mineState == "other" && r.mine && !r.requestedMine -> setLocalMine(id, false)
        }
    }

    /** Abbina un PC trovato: un PIN solo, e i due PC si conoscono a vicenda. */
    fun pair(pc: FoundPc, pin: String, mine: Boolean): Result<BeamRemote> =
        server.pairWith(pc.host, pc.port, pin, mine).onSuccess { r -> _found.value = _found.value.filterNot { it.id == r.id } }

    private fun discover(): List<FoundPc> {
        _scanning.value = true
        try {
            return runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.soTimeout = 250
                    val query = BeamServer.DISCOVERY_QUERY.toByteArray(Charsets.UTF_8)
                    broadcastTargets().forEach { target ->
                        runCatching { socket.send(DatagramPacket(query, query.size, target, BeamServer.UDP_PORT)) }
                    }
                    val found = LinkedHashMap<String, FoundPc>()
                    val buffer = ByteArray(1024)
                    val deadline = System.currentTimeMillis() + DISCOVERY_WINDOW_MS
                    while (System.currentTimeMillis() < deadline) {
                        val packet = DatagramPacket(buffer, buffer.size)
                        try {
                            socket.receive(packet)
                        } catch (_: SocketTimeoutException) {
                            continue
                        }
                        runCatching {
                            val info = json.decodeFromString<BeamInfo>(String(packet.data, packet.offset, packet.length, Charsets.UTF_8))
                            if (info.app == "xaos-beam") found[info.id] = FoundPc(info.id, info.name, packet.address.hostAddress, info.port)
                        }
                    }
                    found.values.toList()
                }
            }.getOrDefault(emptyList())
        } finally {
            _scanning.value = false
        }
    }

    private fun broadcastTargets(): List<InetAddress> {
        val subnets = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses }
                .mapNotNull { it.broadcast }
        }.getOrDefault(emptyList())
        return (subnets + InetAddress.getByName("255.255.255.255")).distinct()
    }

    // ---------------------------------------------------------------- un PC

    private fun remote(id: String): BeamRemote? = settings.data.value.beamRemotes.firstOrNull { it.id == id }

    private fun setState(id: String, change: (RemoteState) -> RemoteState) {
        synchronized(_states) { _states.value = _states.value + (id to change(_states.value[id] ?: RemoteState())) }
    }

    /** Tutto quello che serve con un PC abbinato: catalogo, stato, comandi, preferiti. */
    private inner class RemoteLink(private val id: String) {
        @Volatile private var etag: String? = readCache(id)?.etag
        @Volatile private var catalog: List<BeamTrack>? = readCache(id)?.tracks
        @Volatile private var lastSeq = 0L
        @Volatile private var queueRev = 0L
        @Volatile private var lastSentQueue: List<Long?>? = null
        private val catalogNow = Channel<Unit>(Channel.CONFLATED)
        private val report = Channel<Unit>(Channel.CONFLATED)
        private val syncNow = Channel<Unit>(Channel.CONFLATED)

        suspend fun run() = kotlinx.coroutines.coroutineScope {
            launch { catalogLoop() }
            launch { sessionLoop() }
            launch { reportLoop() }
            launch { syncLoop() }
            // Cosa suona qui: il PC abbinato lo sa subito.
            launch {
                combine(player.current, player.isPlaying, player.queue) { _, _, _ -> Unit }.collect { report.trySend(Unit) }
            }
            // Preferiti e playlist cambiati qui: si allineano poco dopo.
            launch {
                @OptIn(kotlinx.coroutines.FlowPreview::class)
                userData.state.map { it.favorites to it.playlists }.distinctUntilChanged()
                    .debounce(SYNC_DEBOUNCE_MS)
                    .collect { syncNow.trySend(Unit) }
            }
        }

        // ---- catalogo

        private suspend fun catalogLoop() {
            while (currentCoroutineContext().isActive) {
                val result = fetchCatalog()
                setState(id) {
                    when (result) {
                        Fetch.OK -> it.copy(status = RemoteState.Status.ONLINE, trackCount = catalog?.size ?: 0)
                        Fetch.BUSY -> it
                        Fetch.REVOKED -> it.copy(status = RemoteState.Status.REVOKED, now = null)
                        Fetch.UNREACHABLE -> it.copy(status = RemoteState.Status.OFFLINE, now = null)
                    }
                }
                if (result == Fetch.OK) syncNow.trySend(Unit)
                if (result == Fetch.UNREACHABLE) relocate()
                withTimeoutOrNull(if (result == Fetch.OK) CATALOG_CHECK_MS else RETRY_MS) { catalogNow.receive() }
            }
        }

        /** Forse ha solo cambiato indirizzo: lo si cerca per id. */
        private fun relocate() {
            val r = remote(id) ?: return
            val moved = discover().firstOrNull { it.id == id } ?: return
            if (moved.host != r.host || moved.port != r.port) {
                settings.update { s -> s.copy(beamRemotes = s.beamRemotes.map { if (it.id == id) it.copy(host = moved.host, port = moved.port) else it }) }
                catalogNow.trySend(Unit)
            }
        }

        private fun fetchCatalog(): Fetch {
            val r = remote(id) ?: return Fetch.UNREACHABLE
            val since = etag?.takeIf { catalog != null }?.let { "?since=" + java.net.URLEncoder.encode(it, Charsets.UTF_8) }.orEmpty()
            val conn = runCatching { open(URI("${baseUrl(r)}/catalog$since"), r.token) }.getOrElse { return Fetch.UNREACHABLE }
            try {
                if (catalog != null) etag?.let { conn.setRequestProperty("If-None-Match", it) }
                val code = runCatching { conn.responseCode }.getOrElse { return Fetch.UNREACHABLE }
                when (code) {
                    304 -> {
                        if (catalogs.value[id] == null) catalog?.let { publish(it) }
                        return Fetch.OK
                    }
                    401 -> return Fetch.REVOKED
                    503 -> return Fetch.BUSY
                    200 -> Unit
                    else -> return Fetch.UNREACHABLE
                }
                val raw = runCatching { readBody(conn) }.getOrElse { return Fetch.UNREACHABLE }
                val tracks = runCatching {
                    val obj = json.decodeFromString<JsonObject>(raw)
                    if (obj["delta"]?.jsonPrimitive?.booleanOrNull == true) {
                        val delta = json.decodeFromString<BeamCatalogDelta>(raw)
                        val removed = delta.removed.toHashSet()
                        val byId = LinkedHashMap<Long, BeamTrack>()
                        catalog.orEmpty().forEach { if (it.id !in removed) byId[it.id] = it }
                        delta.changed.forEach { byId[it.id] = it }
                        byId.values.toList()
                    } else {
                        json.decodeFromString<BeamCatalog>(raw).tracks
                    }
                }.getOrElse { return Fetch.UNREACHABLE }
                catalog = tracks
                etag = conn.getHeaderField("ETag")
                writeCache(id, CachedCatalog(etag, tracks))
                publish(tracks)
                return Fetch.OK
            } finally {
                conn.disconnect()
            }
        }

        private fun publish(tracks: List<BeamTrack>) {
            catalogs.value = catalogs.value + (id to buildTracks(id, tracks))
        }

        // ---- Connect: lo stato di lui e i comandi per noi

        private suspend fun sessionLoop() {
            var rev = 0L
            var lastData = ""
            while (currentCoroutineContext().isActive) {
                val r = remote(id) ?: return
                val session = runCatching {
                    val conn = open(URI("${baseUrl(r)}/session?rev=$rev&ack=$lastSeq&q=$queueRev"), r.token)
                    conn.readTimeout = SESSION_READ_TIMEOUT_MS
                    try {
                        if (conn.responseCode != 200) error("${conn.responseCode}")
                        json.decodeFromString<BeamSession>(readBody(conn))
                    } finally {
                        conn.disconnect()
                    }
                }.getOrNull()
                if (session == null) {
                    setState(id) { it.copy(now = null) }
                    delay(RETRY_MS)
                    continue
                }
                val pc = session.pc
                val previous = _states.value[id]?.now
                val now = if (!pc.queueIncluded && previous != null) pc.copy(queue = previous.queue, refs = previous.refs) else pc
                if (pc.queueIncluded) queueRev = pc.queueRev
                rev = pc.rev
                followOwnership(id, pc)
                val refusedBefore = previous?.canControl == false
                setState(id) { it.copy(now = now, status = RemoteState.Status.ONLINE) }
                // Lui ha cambiato idea su questo PC (mio o di altri): i permessi qui seguono subito.
                if (refusedBefore != !pc.canControl) server.connect.refreshDevices()
                if (pc.catalog.isNotEmpty() && pc.catalog != etag) catalogNow.trySend(Unit)
                if (pc.data.isNotEmpty() && pc.data != lastData) {
                    lastData = pc.data
                    syncNow.trySend(Unit)
                }
                val commands = session.commands.filter { it.seq == 0L || it.seq > lastSeq }
                commands.maxOfOrNull { it.seq }?.let { if (it > lastSeq) lastSeq = it }
                // Solo un PC mio comanda questo (lui, del resto, ai PC di altri non ne manda).
                if (commands.isNotEmpty() && remote(id)?.mine == true) {
                    kotlinx.coroutines.withContext(Dispatchers.Main) { commands.forEach(server.connect::execute) }
                    report.trySend(Unit)
                }
            }
        }

        /** Cosa suona qui, per lui: quando cambia e comunque ogni tanto. */
        private suspend fun reportLoop() {
            while (currentCoroutineContext().isActive) {
                withTimeoutOrNull(REPORT_EVERY_MS) { report.receive() }
                delay(COALESCE_MS)
                val r = remote(id) ?: return
                val current = player.current.value
                val queue = player.queue.value
                val ids = queue.map { catalogIdOf(it) }
                val same = ids == lastSentQueue
                val state = PhoneNow(
                    track = current?.let {
                        NowTrack(it.title, it.artist, it.album, it.durationMs, pcId = catalogIdOf(it), ref = server.refs.refOf(it))
                    },
                    playing = player.isPlaying.value,
                    positionMs = player.positionMs.value,
                    queue = if (same) emptyList() else ids,
                    index = current?.let { c -> queue.indexOfFirst { it.path == c.path } } ?: -1,
                    queueUnchanged = same,
                    refs = if (same) null else queue.map { server.refs.refOf(it) },
                )
                runCatching {
                    val reply = post(URI("${baseUrl(r)}/state"), r.token, json.encodeToString(state))
                    lastSentQueue = ids
                    if (reply?.contains("needQueue") == true) {
                        lastSentQueue = null
                        report.trySend(Unit)
                    }
                }
            }
        }

        /** L'id nel catalogo di lui di un brano di qui: se è suo (o anche suo). */
        private fun catalogIdOf(track: Track): Long? =
            track.allPaths.firstNotNullOfOrNull { p -> RemoteMedia.parse(p)?.takeIf { it.first == id }?.second }

        // ---- preferiti e playlist

        private suspend fun syncLoop() {
            while (currentCoroutineContext().isActive) {
                withTimeoutOrNull(SYNC_EVERY_MS) { syncNow.receive() }
                val r = remote(id) ?: return
                // Fra due PC miei guida quello con l'id più basso.
                if (!r.mine || server.serverId >= id) continue
                if (_states.value[id]?.status != RemoteState.Status.ONLINE) continue
                for (attempt in 0 until 3) {
                    val outcome = runCatching { syncOnce(r) }.getOrDefault(false)
                    if (outcome) break
                    delay(SYNC_RETRY_MS)
                }
            }
        }

        /** Un giro di allineamento; false se lui è cambiato nel frattempo (si riprova). */
        private fun syncOnce(r: BeamRemote): Boolean {
            val theirs = json.decodeFromString<SharedData>(get(URI("${baseUrl(r)}/userdata"), r.token) ?: error("nessuna risposta"))
            val pending = server.userSync.merge(id, theirs)
            if (!pending.changesNothing(theirs)) {
                val conn = open(URI("${baseUrl(r)}/userdata"), r.token)
                try {
                    conn.requestMethod = "POST"
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    conn.outputStream.use { it.write(json.encodeToString(pending.apply).toByteArray(Charsets.UTF_8)) }
                    when (conn.responseCode) {
                        200 -> Unit
                        409 -> return false
                        else -> error("${conn.responseCode}")
                    }
                } finally {
                    conn.disconnect()
                }
            }
            server.userSync.commit(pending) { hash -> getBytes(URI("${baseUrl(r)}/cover/$hash"), r.token) }
            return true
        }
    }

    private enum class Fetch { OK, UNREACHABLE, REVOKED, BUSY }

    // ---------------------------------------------------------------- utilità

    private fun buildTracks(serverId: String, tracks: List<BeamTrack>): List<Track> = tracks.map { t ->
        Track(
            path = RemoteMedia.pathOf(serverId, t.id),
            size = 0,
            modified = t.modified,
            title = t.title,
            artist = t.artist,
            albumArtist = t.albumArtist,
            album = t.album,
            trackNumber = t.track,
            discNumber = t.disc,
            year = t.year,
            genre = t.genre,
            durationMs = t.durationMs,
            // Se non ce l'ha, la richiesta della copertina risponde 404 e basta.
            hasEmbeddedArt = true,
            hasLyrics = t.lyrics,
        )
    }

    @Serializable
    private data class CachedCatalog(val etag: String?, val tracks: List<BeamTrack>)

    private fun readCache(id: String): CachedCatalog? =
        runCatching { json.decodeFromString<CachedCatalog>(File(dir, "$id.json").readText()) }.getOrNull()

    private fun writeCache(id: String, catalog: CachedCatalog) {
        runCatching {
            dir.mkdirs()
            val tmp = File(dir, "$id.json.tmp")
            tmp.writeText(json.encodeToString(catalog))
            java.nio.file.Files.move(tmp.toPath(), File(dir, "$id.json").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun baseUrl(r: BeamRemote) = "http://${r.host}:${r.port}/beam"

    private fun open(uri: URI, token: String?): HttpURLConnection =
        (uri.toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept-Encoding", "gzip")
            token?.let { setRequestProperty(BeamServer.TOKEN_HEADER, it) }
        }

    private fun readBody(conn: HttpURLConnection): String {
        val stream = if (conn.contentEncoding.equals("gzip", ignoreCase = true)) GZIPInputStream(conn.inputStream) else conn.inputStream
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun get(uri: URI, token: String?): String? {
        val conn = open(uri, token)
        return try {
            if (conn.responseCode != 200) null else readBody(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun getBytes(uri: URI, token: String?): ByteArray? = runCatching {
        val conn = open(uri, token)
        try {
            if (conn.responseCode != 200) null else conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun post(uri: URI, token: String, body: String): String? {
        val conn = open(uri, token)
        return try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode != 200) null else readBody(conn)
        } finally {
            conn.disconnect()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 3_000
        const val READ_TIMEOUT_MS = 15_000
        /** Più lungo dell'attesa del server (12 secondi). */
        const val SESSION_READ_TIMEOUT_MS = 25_000
        const val DISCOVERY_WINDOW_MS = 1_500L
        const val CATALOG_CHECK_MS = 60_000L
        const val RETRY_MS = 8_000L
        const val REPORT_EVERY_MS = 15_000L
        const val COALESCE_MS = 120L
        const val SYNC_DEBOUNCE_MS = 1_500L
        const val SYNC_EVERY_MS = 120_000L
        const val SYNC_RETRY_MS = 2_000L
    }
}
