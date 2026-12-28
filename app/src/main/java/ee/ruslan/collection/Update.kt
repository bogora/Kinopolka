package ee.ruslan.collection

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.concurrent.thread

/** New versions of the app itself, taken from the releases of its GitHub page. */
object Update {
    private const val SOURCE = "https://api.github.com/repos/bogora/Kinopolka/releases/latest"
    private const val DAY = 24 * 3600_000L

    class Version(val name: String, val news: String, val url: String, val size: Long, val sha256: String)

    private val ui by lazy { Handler(Looper.getMainLooper()) }

    /** 0.10.0 is newer than 0.9.1. */
    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }; val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) (x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }).let { if (it != 0) return it > 0 }
        return false
    }

    /** The list of changes as plain text: only the points of the list. */
    fun news(body: String) = body.lines().map { it.trim() }.filter { it.startsWith("- ") || it.startsWith("* ") }
        .joinToString("\n") { "•  " + it.drop(2).replace("**", "").replace("`", "") }

    fun parse(j: JSONObject): Version? {
        val files = j.optJSONArray("assets") ?: return null
        val apk = (0 until files.length()).map { files.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") } ?: return null
        val url = apk.optString("browser_download_url")
        if (!url.startsWith("https://github.com/")) return null
        return Version(j.optString("tag_name").removePrefix("v"), news(j.optString("body")), url, apk.optLong("size"), apk.optString("digest").removePrefix("sha256:"))
    }

    /** [done] gets a newer version, or null when there is none; the second value is false when the page did not answer. */
    fun check(done: (Version?, Boolean) -> Unit) {
        thread {
            var v: Version? = null; var ok = false
            try {
                val c = Addons.open(SOURCE)
                c.connectTimeout = 8000; c.readTimeout = 8000
                try {
                    if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
                    v = parse(JSONObject(c.inputStream.bufferedReader().readText())); ok = true
                } finally { c.disconnect() }
            } catch (e: Exception) { Log.i("Update", "not checked: $e") }
            val found = v?.takeIf { newer(it.name, BuildConfig.VERSION_NAME) }
            Log.i("Update", "have ${BuildConfig.VERSION_NAME}, published ${v?.name}")
            ui.post { done(found, ok) }
        }
    }

    /** A postponed version is offered again in a day, another one at once. */
    fun postponed(v: Version) = Library.prefs.getString("later", "") == v.name && System.currentTimeMillis() - Library.prefs.getLong("laterAt", 0) in 0 until DAY
    fun postpone(v: Version) = Library.prefs.edit().putString("later", v.name).putLong("laterAt", System.currentTimeMillis()).apply()

    private fun file(c: Context) = File(c.cacheDir, "update.apk")

    /** The file is not needed after the installation, or when the person refused it. */
    fun clean(c: Context) { file(c).delete() }

    class Loading { @Volatile var stopped = false }

    /** Downloads and checks the file. [done] gets it, or the reason in words. */
    fun download(c: Context, v: Version, progress: (Int) -> Unit, done: (File?, String) -> Unit): Loading {
        val state = Loading(); val app = c.applicationContext
        thread {
            val f = file(app)
            var why = ""
            try {
                val h = Addons.open(v.url)
                val sum = MessageDigest.getInstance("SHA-256")
                try {
                    if (h.responseCode != 200) throw IOException("HTTP ${h.responseCode}")
                    var got = 0L; var shown = -1
                    h.inputStream.use { from -> f.outputStream().use { to ->
                        val b = ByteArray(64 * 1024)
                        while (!state.stopped) {
                            val n = from.read(b); if (n < 0) break
                            to.write(b, 0, n); sum.update(b, 0, n); got += n
                            val p = if (v.size > 0) (got * 100 / v.size).toInt().coerceAtMost(100) else 0
                            if (p != shown) { shown = p; ui.post { if (!state.stopped) progress(p) } }
                        }
                    } }
                } finally { h.disconnect() }
                val hash = sum.digest().joinToString("") { "%02x".format(it) }
                if (!state.stopped && v.sha256.isNotEmpty() && hash != v.sha256) why = "Файл скачался с ошибкой."
                else if (!state.stopped && !ours(app, f)) why = "Файл подписан чужим ключом, поэтому приложение его не установит."
            } catch (e: Exception) { Log.w("Update", "not downloaded", e); why = "Не удалось скачать. Проверьте интернет." }
            if (state.stopped || why.isNotEmpty()) f.delete()
            if (!state.stopped) ui.post { if (!state.stopped) done(if (why.isEmpty()) f else null, why) }
        }
        return state
    }

    /** The same app, signed with the same key, and not older than this one. */
    private fun ours(c: Context, f: File): Boolean {
        val new = c.packageManager.getPackageArchiveInfo(f.path, signing) ?: return false
        val old = c.packageManager.getPackageInfo(c.packageName, signing)
        val keys = keys(new)
        return new.packageName == c.packageName && keys.isNotEmpty() && keys == keys(old) && code(new) > code(old)
    }

    @Suppress("DEPRECATION")
    private val signing get() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    @Suppress("DEPRECATION")
    private fun keys(p: PackageInfo) = (if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else p.signatures)?.map { it.toCharsString() }?.toSet() ?: emptySet()
    @Suppress("DEPRECATION")
    private fun code(p: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()

    /** Hands the file to Android, which asks the person to confirm. */
    fun install(c: Context, f: File, failed: (String) -> Unit) {
        val app = c.applicationContext
        thread {
            try {
                val all = app.packageManager.packageInstaller
                for (s in all.mySessions) try { all.abandonSession(s.sessionId) } catch (e: Exception) { }
                val id = all.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(app.packageName); setSize(f.length()) })
                all.openSession(id).use { s ->
                    s.openWrite("app", 0, f.length()).use { to -> f.inputStream().use { it.copyTo(to) }; s.fsync(to) }
                    val back = Intent(app, Answer::class.java)
                    s.commit(PendingIntent.getBroadcast(app, id, back, PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0).intentSender)
                }
                Answer.failed = failed
            } catch (e: Exception) { Log.w("Update", "not installed", e); ui.post { failed("Приставка не приняла файл.") } }
        }
    }

    class Answer : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (val s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION") val ask = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                    c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> {}
                else -> { Log.w("Update", "status $s ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}"); failed?.invoke("Приставка не установила обновление.") }
            }
        }
        companion object { var failed: ((String) -> Unit)? = null }
    }
}
