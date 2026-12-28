package ee.ruslan.collection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Pictures: stored on the box for good, decoded no larger than needed. */
object Images {
    private val main = Handler(Looper.getMainLooper())
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 5).toInt()) {
        override fun sizeOf(k: String, b: Bitmap) = b.byteCount
    }
    /** The newest request goes first: it is what the person is looking at. */
    private val pool = ThreadPoolExecutor(3, 3, 5, TimeUnit.SECONDS, object : LinkedBlockingDeque<Runnable>() {
        override fun offer(r: Runnable) = offerFirst(r)
    })
    private val locks = Array(32) { Any() }

    private fun file(url: String) = File(Library.pictureDir,
        MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) })

    /** Downloads the picture if it is not on the box yet. */
    fun fetch(url: String): File? {
        val f = file(url)
        synchronized(locks[(url.hashCode() and 0x7fffffff) % locks.size]) {
            if (f.exists()) return f
            try {
                val c = Addons.open(url)
                try {
                    if (c.responseCode != 200) return null
                    val tmp = File(f.path + ".tmp")
                    tmp.outputStream().use { out -> c.inputStream.use { it.copyTo(out) } }
                    return if (tmp.renameTo(f)) f else null
                } finally { c.disconnect() }
            } catch (e: Exception) { return null }
        }
    }

    private fun decode(f: File, width: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) { f.delete(); return null }
        var s = 1
        while (o.outWidth / (s * 2) >= width) s *= 2
        val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
        return if (width == LOGO && b != null) trim(b) else b
    }

    private fun trim(b: Bitmap): Bitmap {
        val w = b.width; val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var d = -1
        for (y in 0 until h) for (x in 0 until w) if (px[y * w + x] ushr 24 > 24) {
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > d) d = y
        }
        return if (r < 0) b else Bitmap.createBitmap(b, l, t, r - l + 1, d - t + 1)
    }

    /** Calls back on the main thread, at once when the picture is in memory. */
    fun load(url: String, width: Int, done: (Bitmap?) -> Unit) {
        if (url.isEmpty()) return done(null)
        memory.get(url)?.let { return done(it) }
        pool.execute {
            val b = fetch(url)?.let { try { decode(it, width) } catch (e: OutOfMemoryError) { null } }
            if (b != null) memory.put(url, b)
            main.post { done(b) }
        }
    }

    fun into(v: ImageView, url: String, width: Int, done: ((Bitmap?) -> Unit)? = null) {
        v.tag = url
        v.setImageDrawable(null)
        load(url, width) { b ->
            if (v.tag == url) { if (b != null) v.setImageBitmap(b); done?.invoke(b) }
        }
    }

    /** Some logos are black and would vanish on the dark background. */
    fun tooDark(b: Bitmap): Boolean {
        var sum = 0L; var n = 0
        for (y in 0 until b.height step maxOf(1, b.height / 24)) for (x in 0 until b.width step maxOf(1, b.width / 60)) {
            val p = b.getPixel(x, y)
            if (Color.alpha(p) > 128) { sum += maxOf(Color.red(p), Color.green(p), Color.blue(p)); n++ }
        }
        return n > 0 && sum / n < 70
    }
}
