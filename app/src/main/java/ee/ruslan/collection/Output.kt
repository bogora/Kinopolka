package ee.ruslan.collection

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.VideoRendererEventListener
import java.io.File

/**
 * Where the sound is decoded. Usually it goes to the TV as it is on the disc;
 * with [decode] the box turns it into ordinary sound first, which always works but has no Atmos.
 */
@OptIn(UnstableApi::class)
class Renderers(c: Context, private val decode: Boolean) : DefaultRenderersFactory(c) {
    init {
        setEnableDecoderFallback(true)
        // FFmpeg takes only what neither the TV nor the box can: TrueHD when it does not go to the TV as it is.
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
    }

    /** The picture is always left to the box itself. */
    override fun buildVideoRenderers(c: Context, mode: Int, select: MediaCodecSelector, fallback: Boolean, h: Handler, l: VideoRendererEventListener, join: Long, out: ArrayList<Renderer>) =
        super.buildVideoRenderers(c, EXTENSION_RENDERER_MODE_OFF, select, fallback, h, l, join, out)

    @Suppress("DEPRECATION")
    override fun buildAudioSink(c: Context, float: Boolean, params: Boolean): AudioSink? =
        // A sink that is not told about the TV believes it takes only ordinary sound.
        if (decode) DefaultAudioSink.Builder().setEnableFloatOutput(float).build() else super.buildAudioSink(c, float, params)
}

object Screen {
    private val rates = listOf(23.976, 24.0, 25.0, 29.97, 30.0, 50.0, 59.94, 60.0)

    /** Frames per second from the header of an MKV file, or 0. ExoPlayer does not report it. */
    fun frameRate(f: File): Double {
        val ns = Mkv.read(f)?.frameNs ?: 0
        if (ns <= 0) return 0.0
        // Some files give the frame time rounded to 42 ms.
        if (ns == 42_000_000L) return 23.976
        val fps = 1e9 / ns
        return rates.filter { Math.abs(it - fps) < it * 0.0004 }.minByOrNull { Math.abs(it - fps) } ?: 0.0
    }

    /** Switches the TV to the film's own rate. Returns true when the picture will go black for a moment. */
    fun match(a: Activity, fps: Double): Boolean {
        val d = a.display ?: return false
        val now = d.mode
        val best = if (fps <= 0) null else d.supportedModes
            .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
            .map { m -> m to (1..3).minOf { k -> Math.abs(m.refreshRate / k - fps) / fps + (k - 1) * 0.0001 } }
            .filter { it.second < 0.0015 }.minByOrNull { it.second }?.first
        val id = best?.modeId ?: return false
        Log.i("Player", "film $fps fps, screen ${now.refreshRate} -> ${best.refreshRate}")
        if (a.window.attributes.preferredDisplayModeId != id) a.window.attributes = a.window.attributes.apply { preferredDisplayModeId = id }
        return id != now.modeId
    }
}
