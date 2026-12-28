package ee.ruslan.collection

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** The built-in Stremio add-ons. All calls block, so use them off the main thread. */
object Addons {
    private const val TMDB = "https://tmdb.elfhosted.com/%7B%22language%22%3A%22ru-RU%22%7D"
    private const val CINEMETA = "https://v3-cinemeta.strem.io"

    class Found(val id: String, val imdb: String, val name: String, val year: Int, val poster: String)

    fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 40000
        c.setRequestProperty("User-Agent", "Mozilla/5.0")
        return c
    }

    private fun get(url: String): JSONObject {
        var last: Exception = IOException()
        repeat(2) {
            try {
                val c = open(url)
                try {
                    if (c.responseCode == 404) return JSONObject()
                    if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
                    return JSONObject(c.inputStream.bufferedReader().readText())
                } finally { c.disconnect() }
            } catch (e: Exception) { last = e }
        }
        throw IOException(last)
    }

    fun search(kind: String, text: String): List<Found> {
        val q = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
        val a = get("$TMDB/catalog/$kind/tmdb.search/search=$q.json").optJSONArray("metas") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { it.str("id").isNotEmpty() }
            .map { Found(it.str("id"), it.str("imdb_id"), it.str("name"), year(it), size(it.str("poster"), "w342")) }
    }

    /**
     * Finds the film a file name speaks of. Returns null when nothing fits for sure:
     * a wrong poster is worse than none.
     */
    fun match(kind: String, title: String, year: Int, other: String, minutes: () -> Int): String? {
        val all = (search(kind, title) + if (other.isEmpty()) emptyList() else search(kind, other)).distinctBy { it.id }
        fun close(f: Found) = year == 0 || (f.year != 0 && Math.abs(f.year - year) <= 1)
        fun choose(list: List<Found>): String? {
            val exact = list.filter { it.year == year }
            val left = if (exact.isNotEmpty()) exact else list
            if (left.size < 2 || left.size > 5) return left.singleOrNull()?.id
            // Namesakes of one year: the length of the file tells them apart.
            val own = minutes()
            if (own == 0) return null
            val apart = left.map { f -> f to length(get("$TMDB/meta/$kind/${f.id}.json").optJSONObject("meta")?.str("runtime") ?: "") }
            if (apart.any { it.second == 0 }) return null
            return apart.filter { Math.abs(it.second - own) <= 10 }.singleOrNull()?.first?.id
        }
        val want = Names.norm(title)
        val near = all.filter { close(it) }
        val same = near.filter { Names.norm(it.name) == want }
        fun english(l: List<Found>, name: String) = l.filter { it.imdb.isNotEmpty() }.take(6).filter { f ->
            Names.norm(cinemeta(kind, f.imdb)?.str("name") ?: "") == Names.norm(name)
        }
        if (other.isNotEmpty()) {
            // Both titles together say more than either alone.
            choose(english(same, other))?.let { return it }
            if (same.isEmpty()) choose(english(near, other))?.let { return it }
        }
        if (same.isNotEmpty()) return choose(same)
        // The file may be named in English while the add-on answers in Russian.
        return choose(english(near, title))
    }

    private fun cinemeta(kind: String, imdb: String): JSONObject? = get("$CINEMETA/meta/$kind/$imdb.json").optJSONObject("meta")

    fun info(kind: String, id: String): Info? {
        val m = get("$TMDB/meta/$kind/$id.json").optJSONObject("meta") ?: return null
        val imdb = m.str("imdb_id")
        val c = if (imdb.isEmpty()) null else try { cinemeta(kind, imdb) } catch (e: IOException) { null }
        val own = c?.str("imdbRating") ?: ""
        val genres = m.optJSONArray("genres")
        val videos = m.optJSONArray("videos")
        val russian = if (kind != SERIES || videos == null) emptyList() else (0 until videos.length()).map { videos.getJSONObject(it) }.map {
            Episode(it.optInt("season"), it.optInt("episode"), it.str("name"), size(it.str("thumbnail"), "w300"),
                it.str("overview"), runtime(it.str("runtime")))
        }
        // For some series the TMDB add-on knows no episodes; Cinemeta has them in English.
        val have = russian.map { it.season to it.number }.toSet()
        val more = c?.optJSONArray("videos")?.takeIf { kind == SERIES }?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
            .map { Episode(it.optInt("season"), it.optInt("episode", it.optInt("number")), it.str("name").ifEmpty { it.str("title") }, it.str("thumbnail").replace("/w780.", "/w300."), "", "") }
            .filter { (it.season to it.number) !in have }
        return Info(
            id = id, imdb = imdb, name = m.str("name"), year = year(m), released = m.str("released").take(10),
            runtime = runtime(m.str("runtime").ifEmpty { c?.str("runtime") ?: "" }),
            genres = if (genres == null) "" else (0 until minOf(3, genres.length())).joinToString(", ") { genres.getString(it) },
            overview = m.str("description").ifEmpty { c?.str("description") ?: "" },
            poster = size(m.str("poster").ifEmpty { c?.str("poster") ?: "" }, "w342"),
            backdrop = size(m.str("background").ifEmpty { c?.str("background") ?: "" }, "w1280"),
            logo = size(m.str("logo"), "w500"),
            // On a film page the TMDB add-on gives IMDb's number or, without one, its own. Only Cinemeta's is surely IMDb.
            rating = own.ifEmpty { if (imdb.isEmpty()) m.str("imdbRating") else "" },
            ratingSource = if (own.isNotEmpty()) "IMDb" else "TMDB",
            episodes = russian + more,
            loaded = System.currentTimeMillis()
        )
    }

    private fun JSONObject.str(k: String) = if (isNull(k)) "" else optString(k).trim()

    private fun year(o: JSONObject): Int =
        Regex("\\d{4}").find(o.str("releaseInfo").ifEmpty { o.str("year") })?.value?.toInt() ?: 0

    /** TMDB pictures in full size are too heavy for the box. */
    fun size(url: String, w: String) = url.replace(Regex("(image\\.tmdb\\.org/t/p/)(original|w\\d+)/"), "$1$w/")
        .let { if (it.contains("image.tmdb.org") && it.endsWith(".svg")) it.dropLast(4) + ".png" else it }

    /** "1h44min" or "107 min" to "1 ч 44 мин". */
    fun runtime(s: String): String {
        val all = length(s)
        return when {
            all == 0 -> ""
            all < 60 -> "$all мин"
            all % 60 == 0 -> "${all / 60} ч"
            else -> "${all / 60} ч ${all % 60} мин"
        }
    }

    private fun length(s: String): Int {
        val h = Regex("(\\d+)\\s*h").find(s)?.groupValues?.get(1)?.toInt() ?: 0
        val m = Regex("(\\d+)\\s*min").find(s)?.groupValues?.get(1)?.toInt() ?: 0
        return h * 60 + m
    }
}
