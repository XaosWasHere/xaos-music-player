package xaos.desktop.beam

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import xaos.desktop.library.Library
import xaos.desktop.library.LibrarySnapshot
import xaos.desktop.library.Playlist
import xaos.desktop.library.PlaylistCovers
import xaos.desktop.library.SongRef
import xaos.desktop.library.Track
import xaos.desktop.library.UserData
import xaos.desktop.library.UserDataState
import java.io.File
import java.security.MessageDigest
import java.util.Base64

/**
 * Come si scrive un brano quando viaggia fra PC: `beam://<pc>/<id>`. Un brano
 * locale prende l'id di questo PC, uno che arriva da un altro PC resta com'è.
 * Così un preferito messo qui su un brano del PC di sopra è lo stesso brano
 * anche per lui, e per un terzo PC abbinato a entrambi.
 */
class BeamRefs(
    private val selfId: () -> String,
    private val library: Library,
    /** I brani locali per id del catalogo. */
    private val localById: () -> Map<Long, Track>,
) {
    val self: String get() = selfId()

    fun refOf(path: String): String = if (RemoteMedia.isRemote(path)) path else RemoteMedia.pathOf(self, BeamServer.idOf(path))

    fun refOf(track: Track): String = refOf(track.path)

    /** Il percorso con cui questo PC conosce il brano (quello vero, se è suo). */
    fun pathOf(ref: String): String {
        val (server, id) = RemoteMedia.parse(ref) ?: return ref
        return if (server == self) localById()[id]?.path ?: ref else ref
    }

    /** I brani della libreria (anche quelli degli altri PC miei) indicati da [refs]; quelli sconosciuti si saltano. */
    fun tracksOf(refs: List<String>, snapshot: LibrarySnapshot = library.snapshot.value): List<Track> =
        refs.mapNotNull { snapshot.byPath[pathOf(it)] }
}

/** Una playlist come viaggia fra PC. */
@Serializable
data class SharedPlaylist(
    val id: String,
    val name: String,
    val description: String = "",
    val cover: String? = null,
    val refs: List<String> = emptyList(),
)

/** Preferiti e playlist di un PC, con i brani scritti come [BeamRefs]. */
@Serializable
data class SharedData(
    val stamp: String = "",
    val favorites: List<String> = emptyList(),
    val playlists: List<SharedPlaylist> = emptyList(),
    /** Le copertine delle playlist che il PC ha già. */
    val covers: List<String> = emptyList(),
)

/** Lo stato finale per l'altro PC, valido solo se nel frattempo non è cambiato nulla ([forStamp]). */
@Serializable
data class SharedApply(
    val forStamp: String,
    val favorites: List<String>,
    val playlists: List<SharedPlaylist>,
    /** Le copertine che l'altro PC non ha: impronta → JPEG in base64. */
    val covers: Map<String, String> = emptyMap(),
)

/** Com'erano preferiti e playlist alla fine dell'ultimo accordo con un PC. */
@Serializable
data class SharedBase(
    val favorites: Set<String> = emptySet(),
    val playlists: List<SharedPlaylist> = emptyList(),
    val at: Long = 0,
)

/**
 * Preferiti e playlist allineati fra i miei PC.
 *
 * Funziona come lo scambio con il telefono: chi ha cambiato cosa si capisce
 * confrontando ogni lato con l'ultimo accordo ([SharedBase]). Un brano tolto
 * dai preferiti da una parte sparisce anche dall'altra, una playlist cancellata
 * da una parte sparisce ovunque. Fra due PC lo scambio lo guida sempre lo
 * stesso, quello con l'id più basso: due guide con due accordi diversi
 * finirebbero per rimettere quello che l'altro ha tolto.
 *
 * Gli ascolti no: ogni PC tiene le sue statistiche.
 */
class BeamUserSync(
    private val userData: UserData,
    private val library: Library,
    private val refs: BeamRefs,
    private val baseDir: File,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Volatile private var stampCache: Pair<UserDataState, String>? = null

    /** I preferiti e le playlist di qui, scritti per un altro PC. */
    fun export(state: UserDataState = userData.state.value): SharedData {
        val favorites = state.favorites.filterNot(RemoteMedia::isOthers).map(refs::refOf)
        val playlists = state.playlists.map { it.shared() }
        val covers = PlaylistCovers.dir.listFiles()?.filter { it.extension == "jpg" }?.map { it.nameWithoutExtension }.orEmpty()
        return SharedData(stampOf(favorites, playlists), favorites, playlists, covers)
    }

    /** L'impronta di preferiti e playlist: cambia solo quando cambiano loro. */
    fun stamp(): String {
        val state = userData.state.value
        stampCache?.takeIf { it.first === state }?.let { return it.second }
        val data = export(state)
        stampCache = state to data.stamp
        return data.stamp
    }

    private fun stampOf(favorites: List<String>, playlists: List<SharedPlaylist>): String {
        val bytes = json.encodeToString(favorites.sorted() to playlists).toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-1").digest(bytes).take(10).joinToString("") { "%02x".format(it) }
    }

    private fun Playlist.shared() = SharedPlaylist(id, name, description, cover, paths.map(refs::refOf))

    /** Lo stato arrivato da chi guida lo scambio; false se qui è cambiato qualcosa nel frattempo. */
    @Synchronized
    fun apply(incoming: SharedApply): Boolean {
        val before = userData.state.value
        if (export(before).stamp != incoming.forStamp) return false
        saveCovers(incoming.covers)
        val snapshot = library.snapshot.value
        userData.update { now ->
            if (now !== before) return@update now
            val favorites = incoming.favorites.map(refs::pathOf).distinct()
            val playlists = incoming.playlists.map { p ->
                Playlist(p.id, p.name, p.refs.map(refs::pathOf).distinct(), p.description, p.cover)
            }
            // Le preferenze di chi ascolta i PC di altri restano qui: non viaggiano.
            val keptOthers = now.favorites.filter(RemoteMedia::isOthers)
            now.copy(favorites = (favorites + keptOthers).distinct(), playlists = playlists, refs = now.refs + refsFor(favorites + playlists.flatMap { it.paths }, snapshot))
        }
        return true
    }

    private fun saveCovers(covers: Map<String, String>) {
        covers.forEach { (hash, data) ->
            if (!hash.matches(Regex("[0-9a-f]{6,40}"))) return@forEach
            val target = File(PlaylistCovers.dir, "$hash.jpg")
            if (!target.isFile) runCatching { target.writeBytes(Base64.getDecoder().decode(data)) }
        }
    }

    private fun refsFor(paths: List<String>, snapshot: LibrarySnapshot): Map<String, SongRef> =
        paths.mapNotNull { p -> snapshot.byPath[p]?.let { p to SongRef(it.title, it.artist, it.durationMs) } }.toMap()

    // ------------------------------------------------------------ chi guida

    /**
     * L'unione con [theirs], i dati dell'altro PC ([remoteId]). Restituisce
     * cosa mandargli; quando lui ha accettato si chiama [commit], che
     * applica il risultato anche qui.
     */
    fun merge(remoteId: String, theirs: SharedData): Pending {
        val snapshot = library.snapshot.value
        val mine = userData.state.value
        val base = runCatching { json.decodeFromString<SharedBase>(baseFile(remoteId).readText()) }.getOrNull() ?: SharedBase()

        fun unitOfRef(ref: String): String = snapshot.byPath[refs.pathOf(ref)]?.let { "d:${it.path}" } ?: "x:$ref"
        fun unitOfPath(path: String): String = snapshot.byPath[path]?.let { "d:${it.path}" } ?: "x:${refs.refOf(path)}"
        fun pathOfUnit(u: String): String = if (u.startsWith("d:")) u.drop(2) else refs.pathOf(u.drop(2))
        fun refOfUnit(u: String): String = if (u.startsWith("d:")) refs.refOf(u.drop(2)) else u.drop(2)

        // ---- preferiti
        val myFavorites = mine.favorites.filterNot(RemoteMedia::isOthers)
        val mU = myFavorites.map(::unitOfPath).toSet()
        val tU = theirs.favorites.map(::unitOfRef).toSet()
        val bU = base.favorites.map(::unitOfRef).toSet()
        val finalU = (mU + tU + bU).filter { u ->
            val inM = u in mU
            val inT = u in tU
            val inB = u in bU
            when {
                inM != inB -> inM
                inT != inB -> inT
                else -> inM
            }
        }.toSet()
        val keptMine = myFavorites.filter { unitOfPath(it) in finalU }
        val keptMineU = keptMine.map(::unitOfPath).toSet()
        val newMine = keptMine + finalU.filter { it !in keptMineU }.map(::pathOfUnit)
        val keptTheirs = theirs.favorites.filter { unitOfRef(it) in finalU }
        val keptTheirsU = keptTheirs.map(::unitOfRef).toSet()
        val newTheirs = keptTheirs + finalU.filter { it !in keptTheirsU }.map(::refOfUnit)

        // ---- playlist
        val ids = (mine.playlists.map { it.id } + theirs.playlists.map { it.id } + base.playlists.map { it.id }).distinct()
        val outMine = mutableListOf<Playlist>()
        val outTheirs = mutableListOf<SharedPlaylist>()
        for (id in ids) {
            val m = mine.playlists.firstOrNull { it.id == id }
            val t = theirs.playlists.firstOrNull { it.id == id }
            val b = base.playlists.firstOrNull { it.id == id }
            if (b != null && (m == null || t == null)) continue
            if (m == null && t == null) continue
            val mShared = m?.shared()
            fun <T> pick(mv: T?, tv: T?, bv: T?): T? = when {
                m == null -> tv
                t == null -> mv
                b != null && mv != bv -> mv
                b != null -> tv
                else -> mv
            }
            val name = pick(mShared?.name, t?.name, b?.name)!!
            val description = pick(mShared?.description, t?.description, b?.description).orEmpty()
            val cover = pick(mShared?.cover, t?.cover, b?.cover)
            val mItems = m?.paths?.map(::unitOfPath)
            val tItems = t?.refs?.map(::unitOfRef)
            val items = when {
                mItems == null -> tItems!!
                tItems == null -> mItems
                b == null -> mItems + tItems.filter { it !in mItems }
                else -> {
                    val bItems = b.refs.map(::unitOfRef)
                    val mChanged = mItems != bItems
                    val tChanged = tItems != bItems
                    when {
                        !tChanged -> mItems
                        !mChanged -> tItems
                        else -> {
                            val removedT = (bItems - tItems.toSet()).toSet()
                            mItems.filter { it !in removedT } + tItems.filter { it !in bItems && it !in mItems }
                        }
                    }
                }
            }.distinct()
            outMine += Playlist(id, name, items.map(::pathOfUnit).distinct(), description, cover)
            outTheirs += SharedPlaylist(id, name, description, cover, items.map(::refOfUnit))
        }

        val missingCovers = outTheirs.mapNotNull { it.cover }.distinct().filter { it !in theirs.covers }
            .mapNotNull { h -> PlaylistCovers.fileOf(h)?.let { h to Base64.getEncoder().encodeToString(it.readBytes()) } }.toMap()
        return Pending(
            remoteId = remoteId,
            before = mine,
            apply = SharedApply(theirs.stamp, newTheirs.distinct(), outTheirs, missingCovers),
            favorites = newMine.distinct(),
            playlists = outMine,
        )
    }

    /** Il risultato di [merge], in attesa che l'altro PC lo accetti. */
    class Pending(
        val remoteId: String,
        val before: UserDataState,
        val apply: SharedApply,
        val favorites: List<String>,
        val playlists: List<Playlist>,
    ) {
        /** Niente da cambiare da nessuna delle due parti. */
        fun changesNothing(theirs: SharedData): Boolean =
            apply.favorites.toSet() == theirs.favorites.toSet() && apply.playlists == theirs.playlists &&
                favorites.toSet() == before.favorites.filterNot(RemoteMedia::isOthers).toSet() && playlists == before.playlists
    }

    /** L'altro PC ha accettato: lo stesso risultato qui, e l'accordo si ricorda. */
    fun commit(pending: Pending, theirCovers: (String) -> ByteArray?) {
        pending.playlists.mapNotNull { it.cover }.distinct().filter { PlaylistCovers.fileOf(it) == null }.forEach { hash ->
            theirCovers(hash)?.let { runCatching { File(PlaylistCovers.dir, "$hash.jpg").writeBytes(it) } }
        }
        val snapshot = library.snapshot.value
        userData.update { now ->
            // Cambiato qualcosa qui durante lo scambio: si tiene sopra, andrà al prossimo giro.
            val addedMeanwhile = now.favorites - pending.before.favorites.toSet()
            val removedMeanwhile = (pending.before.favorites - now.favorites.toSet()).toSet()
            val keptOthers = now.favorites.filter(RemoteMedia::isOthers)
            val favorites = (pending.favorites.filter { it !in removedMeanwhile } + addedMeanwhile + keptOthers).distinct()
            val playlists = if (now.playlists == pending.before.playlists) pending.playlists else now.playlists
            now.copy(favorites = favorites, playlists = playlists, refs = now.refs + refsFor(favorites + playlists.flatMap { it.paths }, snapshot))
        }
        val base = SharedBase(pending.apply.favorites.toSet(), pending.apply.playlists, System.currentTimeMillis())
        runCatching {
            baseDir.mkdirs()
            baseFile(pending.remoteId).writeText(json.encodeToString(base))
        }
    }

    /** Dimentica l'accordo con un PC tolto dall'elenco: se torna, si riparte dall'unione. */
    fun forget(remoteId: String) {
        baseFile(remoteId).delete()
    }

    private fun baseFile(remoteId: String) = File(baseDir, remoteId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")
}
