package xaos.desktop.beam

import xaos.desktop.library.Track
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

/**
 * I brani degli altri PC abbinati, per chi li deve suonare o mostrare.
 *
 * Un brano di un altro PC ha come percorso `beam://<id del PC>/<id del brano>`:
 * lo stesso ovunque, per cui i preferiti e le playlist che lo contengono
 * valgono anche su un terzo PC, e un brano locale si scrive così
 * (con l'id di questo PC) quando viaggia verso un altro.
 *
 * Il player, le copertine e i testi vengono qui a chiedere dove prenderlo:
 * gli indirizzi li tiene aggiornati [BeamClient].
 */
object RemoteMedia {

    const val SCHEME = "beam://"

    /** Dove raggiungere un PC, e se è mio. */
    data class Endpoint(val name: String, val baseUrl: String, val token: String, val mine: Boolean)

    @Volatile var endpoints: Map<String, Endpoint> = emptyMap()

    fun isRemote(path: String): Boolean = path.startsWith(SCHEME)

    fun pathOf(serverId: String, trackId: Long): String = "$SCHEME$serverId/$trackId"

    /** L'id del PC e quello del brano; null se non è un brano di un altro PC. */
    fun parse(path: String): Pair<String, Long>? {
        if (!isRemote(path)) return null
        val rest = path.removePrefix(SCHEME)
        val id = rest.substringAfter('/', "").toLongOrNull() ?: return null
        return rest.substringBefore('/') to id
    }

    fun serverOf(path: String): String? = parse(path)?.first

    /** Un brano di un PC di qualcun altro: si ascolta, ma non entra in preferiti, playlist e ascolti. */
    fun isOthers(path: String): Boolean = serverOf(path)?.let { endpoints[it]?.mine == false } == true

    /** Il nome del PC da cui arriva il brano. */
    fun deviceName(path: String): String? = serverOf(path)?.let { endpoints[it]?.name }

    fun streamUrl(path: String): String? {
        val (server, id) = parse(path) ?: return null
        val e = endpoints[server] ?: return null
        return "${e.baseUrl}/track/$id?k=${URLEncoder.encode(e.token, Charsets.UTF_8)}"
    }

    fun artBytes(path: String, side: Int = 512): ByteArray? = get(path, "art", "s=$side")

    fun lyrics(path: String): String? = get(path, "lyrics")?.toString(Charsets.UTF_8)?.takeIf { it.isNotBlank() }

    private fun get(path: String, what: String, query: String = ""): ByteArray? {
        val (server, id) = parse(path) ?: return null
        val e = endpoints[server] ?: return null
        return runCatching {
            val conn = URI("${e.baseUrl}/$what/$id" + if (query.isEmpty()) "" else "?$query").toURL().openConnection() as HttpURLConnection
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.setRequestProperty(BeamServer.TOKEN_HEADER, e.token)
            try {
                if (conn.responseCode != 200) null else conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private const val CONNECT_TIMEOUT_MS = 3_000
    private const val READ_TIMEOUT_MS = 15_000
}

/** Un brano che sta su un altro PC e arriva in streaming. */
val Track.isRemote: Boolean get() = RemoteMedia.isRemote(path)
