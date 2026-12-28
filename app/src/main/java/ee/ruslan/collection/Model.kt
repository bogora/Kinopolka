package ee.ruslan.collection

import org.json.JSONArray
import org.json.JSONObject

const val MOVIE = "movie"
const val SERIES = "series"

/** One video file on the disk. [root] is the folder it was found in: while that is missing, the file is remembered, not dropped. */
data class VideoFile(
    val path: String, val root: String, val kind: String, val title: String, val year: Int,
    val quality: String, val season: Int, val episode: Int, val size: Long,
    val other: String = ""
) {
    /** Files with one key are the same film or series. Choices and stop places are kept by it. */
    val key get() = "$kind|${Names.norm(title)}|$year"

    fun json() = JSONObject().put("path", path).put("root", root).put("kind", kind).put("title", title).put("year", year)
        .put("quality", quality).put("season", season).put("episode", episode).put("size", size).put("other", other)

    companion object {
        fun of(o: JSONObject) = VideoFile(
            o.getString("path"), o.getString("root"), o.getString("kind"), o.getString("title"), o.getInt("year"),
            o.getString("quality"), o.getInt("season"), o.getInt("episode"), o.getLong("size"), o.optString("other")
        )
    }
}

data class Episode(val season: Int, val number: Int, val name: String, val image: String, val overview: String, val runtime: String) {
    fun json() = JSONObject().put("s", season).put("n", number).put("name", name).put("img", image).put("text", overview).put("run", runtime)

    companion object {
        fun of(o: JSONObject) = Episode(o.getInt("s"), o.getInt("n"), o.optString("name"), o.optString("img"), o.optString("text"), o.optString("run"))
    }
}

/** Description of a film or series from the add-ons, stored on the box. */
data class Info(
    val id: String, val imdb: String, val name: String, val year: Int, val released: String, val runtime: String,
    val genres: String, val overview: String, val poster: String, val backdrop: String, val logo: String,
    val rating: String, val ratingSource: String, val episodes: List<Episode>, val loaded: Long
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("imdb", imdb).put("name", name).put("year", year).put("released", released)
        .put("runtime", runtime).put("genres", genres).put("overview", overview).put("poster", poster).put("backdrop", backdrop)
        .put("logo", logo).put("rating", rating).put("ratingSource", ratingSource).put("loaded", loaded)
        .put("episodes", JSONArray().also { a -> episodes.forEach { a.put(it.json()) } })

    companion object {
        fun of(o: JSONObject) = Info(
            o.getString("id"), o.optString("imdb"), o.optString("name"), o.optInt("year"), o.optString("released"), o.optString("runtime"),
            o.optString("genres"), o.optString("overview"), o.optString("poster"), o.optString("backdrop"), o.optString("logo"),
            o.optString("rating"), o.optString("ratingSource"),
            o.optJSONArray("episodes").let { a -> if (a == null) emptyList() else List(a.length()) { Episode.of(a.getJSONObject(it)) } },
            o.optLong("loaded")
        )
    }
}

/** One poster in the collection: a film in all its qualities, or a whole series. */
class Card(val files: List<VideoFile>, val info: Info?, val searching: Boolean) {
    val key = files[0].key
    val kind = files[0].kind
    val title = info?.name?.ifEmpty { null } ?: files[0].title
    val year = info?.year?.takeIf { it > 0 } ?: files.maxOf { it.year }
    val sortDate = info?.released?.takeIf { it.length >= 10 && it.startsWith(year.toString()) } ?: "$year-99"

    /** A film's files, the best quality first. */
    val versions = files.sortedWith(compareByDescending<VideoFile> { rank(it.quality) }.thenByDescending { it.size })
    val seasons = files.map { it.season }.distinct().sortedBy { if (it == 0) Int.MAX_VALUE else it }
    val best = versions[0].quality
    /** One film in several files, to be watched one after another. */
    val parts = kind == MOVIE && files.any { it.episode > 0 }

    /** Each episode once, the best quality of it, in watching order. */
    val episodes = files.groupBy { it.season to it.episode }.values.map { g -> g.maxBy { rank(it.quality) } }
        .sortedWith(compareBy({ if (it.season == 0) Int.MAX_VALUE else it.season }, { it.episode }, { it.path }))

    fun episodeInfo(f: VideoFile) = info?.episodes?.firstOrNull { it.season == f.season && it.number == f.episode }

    companion object {
        fun rank(q: String) = when (q) { "4K" -> 3; "1080p" -> 2; "720p" -> 1; else -> 0 }
    }
}
