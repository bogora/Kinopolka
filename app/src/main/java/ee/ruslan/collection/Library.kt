package ee.ruslan.collection

import android.Manifest
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.storage.StorageManager
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Library.start(this)
    }
}

/** The collection: which files there are, what they are, and where watching stopped. */
object Library {
    private const val TAG = "Library"
    private val video = setOf("mkv", "mp4", "m4v", "avi", "mov", "ts", "m2ts", "webm", "wmv", "mpg", "mpeg")

    class Folder(val path: String, val kind: String, val added: Boolean)

    private lateinit var app: Context
    lateinit var prefs: SharedPreferences
    private val main = Handler(Looper.getMainLooper())
    private val scanner = Executors.newSingleThreadExecutor()
    private val finder = Executors.newFixedThreadPool(3)

    private var files: List<VideoFile> = emptyList()
    private val matches = HashMap<String, String>()
    private val infos = HashMap<String, Info>()
    private val busy = HashSet<String>()
    /** Not found by the add-on; not asked again until the next start or "Обновить коллекцию". */
    private val unknown = HashSet<String>()

    var cards: List<Card> = emptyList(); private set
    /** The disk with (a part of) the collection is not connected. */
    var diskMissing = false; private set
    var scanned = false; private set
    val listeners = LinkedHashSet<() -> Unit>()

    fun start(context: Context) {
        app = context
        prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
        try {
            read("files.json")?.let { s -> JSONArray(s).let { a -> files = List(a.length()) { VideoFile.of(a.getJSONObject(it)) } } }
            read("matches.json")?.let { s -> JSONObject(s).let { o -> o.keys().forEach { matches[it] = o.getString(it) } } }
            matches.values.toSet().forEach { id -> read(infoFile(id))?.let { infos[id] = Info.of(JSONObject(it)) } }
        } catch (e: Exception) { Log.w(TAG, "stored collection", e) }
        rebuild()
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED); addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT); addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL); addAction(Intent.ACTION_MEDIA_SCANNER_FINISHED)
            addDataScheme("file")
        }
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { main.removeCallbacks(rescan); main.postDelayed(rescan, 1000) }
        }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, f, Context.RECEIVER_EXPORTED) else app.registerReceiver(r, f)
    }

    private val rescan = Runnable { scan() }

    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
    fun allowed() = app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    // Folders

    /** Connected disks: path and the name to show. */
    fun disks(removableOnly: Boolean): List<Pair<File, String>> =
        app.getSystemService(StorageManager::class.java).storageVolumes
            .filter { it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY }
            .filter { !removableOnly || it.isRemovable }
            .mapNotNull { v ->
                val dir = if (Build.VERSION.SDK_INT >= 30) v.directory else try {
                    File(v.javaClass.getMethod("getPath").invoke(v) as String)
                } catch (e: Exception) { null }
                dir?.let { it to v.getDescription(app) }
            }

    private fun addedFolders(): List<Folder> = JSONArray(prefs.getString("folders", "[]")).let { a ->
        List(a.length()) { a.getJSONObject(it) }.map { Folder(it.getString("path"), it.getString("kind"), true) }
    }

    /** Movies and TV Shows on every connected disk, and folders chosen in the settings. */
    fun folders(): List<Folder> {
        val auto = disks(true).flatMap { (d, _) ->
            (d.listFiles() ?: emptyArray()).filter { it.isDirectory }.sorted().mapNotNull {
                when (it.name.lowercase()) {
                    "movies" -> Folder(it.path, MOVIE, false)
                    "tv shows" -> Folder(it.path, SERIES, false)
                    else -> null
                }
            }
        }
        val added = addedFolders()
        return auto.filter { a -> added.none { it.path == a.path } } + added
    }

    fun addFolder(path: String, kind: String) = saveFolders(addedFolders().filter { it.path != path } + Folder(path, kind, true))
    fun removeFolder(path: String) {
        files = files.filter { it.root != path }
        saveFolders(addedFolders().filter { it.path != path })
    }

    private fun saveFolders(l: List<Folder>) {
        prefs.edit().putString("folders", JSONArray().also { a -> l.forEach { a.put(JSONObject().put("path", it.path).put("kind", it.kind)) } }.toString()).apply()
        scan()
    }

    // Scanning. The disk is only ever read.

    fun scan(done: (() -> Unit)? = null) {
        if (!allowed()) { scanned = true; changed(); done?.invoke(); return }
        scanner.execute {
            val found = ArrayList<VideoFile>()
            var connected: List<String> = emptyList()
            var ok = true
            try {
                connected = disks(false).map { it.first.path }
                for (r in folders()) File(r.path).takeIf { it.isDirectory }?.let { if (r.kind == MOVIE) movies(it, r.path, found, 0) else series(it, r.path, found) }
            } catch (e: Exception) { Log.w(TAG, "scan", e); ok = false }
            if (ok) measure(found)
            main.post {
                fun there(f: VideoFile) = connected.any { f.path.startsWith("$it/") }
                if (ok) {
                    val gone = files.filter { !there(it) }
                    files = (found + gone).distinctBy { it.path }
                    diskMissing = gone.isNotEmpty()
                    write("files.json", JSONArray().also { a -> files.forEach { a.put(it.json()) } }.toString())
                }
                scanned = true
                Log.i(TAG, "files ${files.size}, found ${found.size}, disk missing $diskMissing")
                rebuild()
                recognise()
                done?.invoke()
            }
        }
    }

    /** The real picture size is surer than the words in the name. Each file is looked into once. */
    private fun measure(l: MutableList<VideoFile>) {
        val known = try { JSONObject(read("picture.json") ?: "{}") } catch (e: Exception) { JSONObject() }
        var new = 0
        for ((i, f) in l.withIndex()) {
            if (!f.path.endsWith(".mkv", true)) continue
            val id = "${f.path}|${f.size}"
            if (!known.has(id)) { known.put(id, (Mkv.read(File(f.path)) ?: continue).quality); new++ }
            l[i] = f.copy(quality = known.getString(id))
        }
        if (new > 0) write("picture.json", known.toString())
    }

    private fun isVideo(f: File) = f.isFile && !f.name.startsWith(".") && f.extension.lowercase() in video

    private fun movies(dir: File, root: String, out: MutableList<VideoFile>, depth: Int) {
        val all = dir.listFiles() ?: return
        val videos = all.filter { isVideo(it) }
        for (f in videos) {
            var p = Names.parse(f.nameWithoutExtension)
            // A lone file with a poor name takes the title from its own folder.
            if (p.year == 0 && depth > 0 && videos.size == 1) Names.parse(dir.name).let { d ->
                if (d.year > 0) p = d.copy(quality = p.quality.ifEmpty { d.quality })
            }
            out += VideoFile(f.path, root, MOVIE, p.title, p.year, p.quality, 0, p.part, f.length(), p.other)
        }
        if (depth < 4) all.filter { it.isDirectory && !it.name.startsWith(".") }.forEach { movies(it, root, out, depth + 1) }
    }

    private fun series(root: File, rootPath: String, out: MutableList<VideoFile>) {
        for (entry in (root.listFiles() ?: return)) {
            if (isVideo(entry)) {
                add(entry, rootPath, Names.parse(Names.beforeEpisode(entry.nameWithoutExtension)), null, out)
            } else if (entry.isDirectory && !entry.name.startsWith(".")) {
                walk(entry, rootPath, Names.parse(entry.name), null, out, 0)
            }
        }
    }

    private fun walk(dir: File, root: String, show: Parsed, season: Int?, out: MutableList<VideoFile>, depth: Int) {
        for (f in (dir.listFiles() ?: return)) {
            if (isVideo(f)) add(f, root, show, season, out)
            else if (f.isDirectory && depth < 3 && !f.name.startsWith(".")) walk(f, root, show, Names.season(f.name) ?: season, out, depth + 1)
        }
    }

    private fun add(f: File, root: String, show: Parsed, season: Int?, out: MutableList<VideoFile>) {
        val name = f.nameWithoutExtension
        val e = Names.episode(name, season)
        out += VideoFile(f.path, root, SERIES, show.title, show.year, Names.quality(name).ifEmpty { show.quality },
            e?.first ?: season ?: 1, e?.second ?: (out.count { it.title == show.title } + 1), f.length(), show.other)
    }

    // Recognition

    private fun recognise(again: Boolean = false) {
        val groups = files.groupBy { it.key }
        for ((key, g) in groups) {
            val id = matches[key]
            val info = id?.let { infos[it] }
            val fresh = info != null && !again && (g[0].kind == MOVIE || info.episodes.isNotEmpty()) && System.currentTimeMillis() - info.loaded < 14L * 24 * 3600 * 1000
            if (fresh) { finder.execute { pictures(info!!, g) }; continue }
            if (key in unknown && !again) continue
            if (!busy.add(key)) continue
            finder.execute {
                var newId = id
                var got: Info? = null
                var answered = false
                try {
                    newId = id ?: Addons.match(g[0].kind, g[0].title, g[0].year, g[0].other) { if (g[0].kind == MOVIE && g.none { it.episode > 0 }) Mkv.read(File(g[0].path))?.minutes ?: 0 else 0 }
                    if (newId != null) got = Addons.info(g[0].kind, newId)
                    answered = true
                    Log.i(TAG, "$key -> $newId ${got?.name}")
                } catch (e: IOException) { Log.i(TAG, "$key: no answer, ${e.message}") }
                main.post {
                    busy.remove(key)
                    if (answered && newId == null) unknown += key else unknown -= key
                    // A choice made by hand meanwhile wins.
                    if (got != null && newId != null && (matches[key] ?: newId) == newId) store(key, newId, got)
                    rebuild()
                }
                got?.let { pictures(it, g) }
            }
        }
        rebuild()
    }

    private fun store(key: String, id: String, info: Info) {
        matches[key] = id
        infos[id] = info
        write(infoFile(id), info.json().toString())
        write("matches.json", JSONObject(matches as Map<*, *>).toString())
    }

    /** Keeps every picture of the collection on the box, so it opens without the internet. */
    private fun pictures(i: Info, g: List<VideoFile>) {
        val mine = g.map { it.season to it.episode }.toSet()
        for (u in listOf(i.poster, i.backdrop, i.logo) + i.episodes.filter { (it.season to it.number) in mine }.map { it.image })
            if (u.isNotEmpty()) Images.fetch(u)
    }

    /** The person picked the right film for this card. */
    fun choose(card: Card, id: String, done: (Boolean) -> Unit) {
        finder.execute {
            val info = try { Addons.info(card.kind, id) } catch (e: IOException) { null }
            main.post {
                if (info != null) { card.files.map { it.key }.distinct().forEach { store(it, id, info) }; rebuild() }
                done(info != null)
            }
            info?.let { pictures(it, card.files) }
        }
    }

    /** "Обновить коллекцию": look through the folders and ask the add-ons anew. */
    fun refresh(done: () -> Unit) = scan { recognise(true); done() }

    val searching get() = busy.size

    private fun rebuild() {
        val sign = if (prefs.getBoolean("newFirst", false)) -1 else 1
        cards = files.groupBy { f -> matches[f.key]?.let { "${f.kind}|$it" } ?: f.key }.values.map { g ->
            Card(g, matches[g[0].key]?.let { infos[it] }, g[0].key in busy)
        }.sortedWith { a, b ->
            // Files without a year go to the end in either order.
            if ((a.year == 0) != (b.year == 0)) (if (a.year == 0) 1 else -1)
            else (a.sortDate.compareTo(b.sortDate).takeIf { it != 0 } ?: a.title.compareTo(b.title)) * sign
        }
        changed()
    }

    fun card(key: String?) = cards.firstOrNull { c -> c.files.any { it.key == key } }
    fun reorder() = rebuild()
    private fun changed() = listeners.toList().forEach { it() }

    // Stop places

    class Stop(val position: Long, val duration: Long, val time: Long) {
        val finished get() = duration > 0 && position >= duration * 95 / 100
        val started get() = position > 0 && !finished
        val part get() = if (duration > 0) position.toFloat() / duration else 0f
    }

    // Kept by file name, not by poster, so correcting a wrong film does not lose the place.
    private fun stopKey(f: VideoFile) = "stop|${f.key}|" + if (f.kind == SERIES || f.episode > 0) "${f.season}x${f.episode}" else ""

    fun stop(c: Card, f: VideoFile): Stop? = c.files.filter { it.season == f.season && it.episode == f.episode }.map { stopKey(it) }.distinct()
        .mapNotNull { prefs.getString(it, null) }.map { s -> s.split(',').map { it.toLong() } }.maxByOrNull { it[2] }?.let { Stop(it[0], it[1], it[2]) }

    fun saveStop(f: VideoFile, position: Long, duration: Long) =
        prefs.edit().putString(stopKey(f), "$position,$duration,${System.currentTimeMillis()}").apply()

    /** The sound ([text] = false) or subtitle line chosen for this film or series; "off" when the subtitles were turned off. */
    fun line(c: Card, text: Boolean): String? = prefs.getString((if (text) "subs|" else "audio|") + c.key, null)
    fun rememberLine(c: Card, text: Boolean, line: String) = prefs.edit().putString((if (text) "subs|" else "audio|") + c.key, line).apply()

    /** Subtitles are turned off for every film in the settings. */
    var noSubtitles: Boolean
        get() = prefs.getString("subs", null) == "off"
        set(off) = prefs.edit().putString("subs", if (off) "off" else "on").apply()

    fun rememberVersion(c: Card, path: String) = prefs.edit().putString("version|${c.key}", path).apply()
    fun lastVersion(c: Card) = c.versions.indexOfFirst { it.path == prefs.getString("version|${c.key}", null) }.coerceAtLeast(0)

    /** The episode to go on with: the one watched last, or the one after it when that is finished. */
    fun nextEpisode(c: Card): VideoFile {
        val last = c.episodes.filter { stop(c, it) != null }.maxByOrNull { stop(c, it)!!.time } ?: return c.episodes[0]
        if (stop(c, last)?.finished != true) return last
        return c.episodes.getOrNull(c.episodes.indexOf(last) + 1) ?: last
    }

    // Storage

    private fun infoFile(id: String) = "info_" + id.replace(Regex("[^\\w]"), "_") + ".json"
    private fun read(name: String): String? = File(app.filesDir, name).takeIf { it.exists() }?.readText()
    private fun write(name: String, text: String) {
        try {
            val tmp = File(app.filesDir, "$name.tmp")
            tmp.writeText(text)
            tmp.renameTo(File(app.filesDir, name))
        } catch (e: IOException) { Log.w(TAG, name, e) }
    }

    val pictureDir by lazy { File(app.filesDir, "img").also { it.mkdirs() } }
}
