package ee.ruslan.collection

import java.io.File

/** The few facts the app needs from the beginning of an MKV file. The file is only read. */
class Mkv(val width: Int, val height: Int, val frameNs: Long, val minutes: Int) {
    /** Old films are narrow and new ones low, so either side may tell. */
    val quality get() = when {
        width >= 3000 || height >= 1700 -> "4K"
        width >= 1800 || height >= 900 -> "1080p"
        width >= 1200 || height >= 700 -> "720p"
        else -> ""
    }

    companion object {
        fun read(f: File): Mkv? = try {
            val b = ByteArray(minOf(f.length(), 2L shl 20).toInt())
            f.inputStream().use { s -> var n = 0; while (n < b.size) { val r = s.read(b, n, b.size - n); if (r < 0) break; n += r } }
            parse(b)
        } catch (e: Exception) { null }

        fun parse(b: ByteArray): Mkv? {
            var found: Mkv? = null
            var scale = 1_000_000L
            var length = 0.0
            each(b, 0, b.size) { id, i, e ->
                if (id == 0x18538067L) each(b, i, e) { id2, i2, e2 ->
                    if (id2 == 0x1549A966L) each(b, i2, e2) { id3, i3, e3 ->
                        if (id3 == 0x2AD7B1L) scale = number(b, i3, e3)
                        if (id3 == 0x4489L) length = number(b, i3, e3).let { if (e3 - i3 == 4) Float.fromBits(it.toInt()).toDouble() else Double.fromBits(it) }
                    }
                    if (id2 == 0x1654AE6BL) each(b, i2, e2) { id3, i3, e3 ->
                        if (id3 == 0xAEL && found == null) {
                            var type = 0L; var width = 0L; var height = 0L; var ns = 0L
                            each(b, i3, e3) { id4, i4, e4 ->
                                when (id4) {
                                    0x83L -> type = number(b, i4, e4)
                                    0x23E383L -> ns = number(b, i4, e4)
                                    0xE0L -> each(b, i4, e4) { id5, i5, e5 ->
                                        if (id5 == 0xB0L) width = number(b, i5, e5)
                                        if (id5 == 0xBAL) height = number(b, i5, e5)
                                    }
                                }
                            }
                            if (type == 1L) found = Mkv(width.toInt(), height.toInt(), ns, (length * scale / 60e9).toInt())
                        }
                    }
                }
            }
            return found
        }

        private fun number(b: ByteArray, i: Int, e: Int): Long { var v = 0L; for (k in i until e) v = v shl 8 or (b[k].toLong() and 0xFF); return v }

        /** Goes through the elements between [from] and [to]; one of unknown size lasts to the end. */
        private inline fun each(b: ByteArray, from: Int, to: Int, f: (Long, Int, Int) -> Unit) {
            var i = from
            while (i < to) {
                val idLen = Integer.numberOfLeadingZeros(b[i].toInt() and 0xFF) - 23
                if (idLen > 4 || i + idLen >= to) return
                val id = number(b, i, i + idLen)
                i += idLen
                val len = Integer.numberOfLeadingZeros(b[i].toInt() and 0xFF) - 23
                if (len > 8 || i + len > to) return
                val size = number(b, i, i + len) and ((1L shl 7 * len) - 1)
                i += len
                val end = if (size == (1L shl 7 * len) - 1 || size > to - i) to else i + size.toInt()
                f(id, i, end)
                i = end
            }
        }
    }
}
