package ee.ruslan.collection

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.StuckPlayerException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.ui.PlayerView
import java.io.File
import java.util.Locale

private const val TAG = "Player"

/** One sound or subtitle line of the file. */
class Track(val name: String, val on: Boolean, val pick: () -> Unit)

/** What the player tells the screen. */
interface Watcher {
    fun waiting(on: Boolean)
    fun going()
    fun ended()
    /** [sound]: the fault may be only in how the sound is given to the TV. */
    fun failed(why: String, sound: Boolean)
}

/** Plays one file: the sound goes to the TV untouched, HDR and Dolby Vision are switched on. */
@OptIn(UnstableApi::class)
class Exo(a: PlayerActivity, view: PlayerView, path: String, from: Long, decode: Boolean, private val to: Watcher) {
    private val started = android.os.SystemClock.elapsedRealtime()
    private var over = false
    // For files on a disk the library keeps only 20 MB ready: 1.5 seconds of a heavy 4K film, too little even to start the sound.
    private val p = ExoPlayer.Builder(a, Renderers(a, decode))
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMsForLocalPlayback(12000, 30000, 1500, 2000).setTargetBufferBytes(150 shl 20).build()).build()

    init {
        val audio = Library.prefs.getString("audio", "eng")!!
        val subs = Library.prefs.getString("subs", "rus")!!
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguage(audio.ifEmpty { null })
            .setPreferredTextLanguage(if (subs == "off") null else subs)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subs == "off").build()
        p.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(t: AnalyticsListener.EventTime, n: String, a: Long, b: Long) { Log.i(TAG, "video decoder $n") }
            override fun onAudioDecoderInitialized(t: AnalyticsListener.EventTime, n: String, a: Long, b: Long) { Log.i(TAG, "audio decoder $n") }
            override fun onVideoInputFormatChanged(t: AnalyticsListener.EventTime, f: Format, r: DecoderReuseEvaluation?) { Log.i(TAG, "video ${Format.toLogString(f)}") }
            override fun onAudioTrackInitialized(t: AnalyticsListener.EventTime, c: AudioSink.AudioTrackConfig) { Log.i(TAG, "audio out encoding ${c.encoding} rate ${c.sampleRate}") }
            override fun onRenderedFirstFrame(t: AnalyticsListener.EventTime, o: Any, ms: Long) { Log.i(TAG, "first frame after ${android.os.SystemClock.elapsedRealtime() - started} ms") }
        })
        p.addListener(object : Player.Listener {
            override fun onTracksChanged(t: Tracks) {
                for (g in t.groups) for (i in 0 until g.length)
                    Log.i(TAG, "track ${if (g.isTrackSelected(i)) "*" else " "} ${Format.toLogString(g.getTrackFormat(i))} support=${g.getTrackSupport(i)}")
                // Without a decoder ExoPlayer reports nothing: the film goes on without picture or sound.
                for (type in listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO))
                    if (t.containsType(type) && !t.isTypeSupported(type, true)) return fail(if (type == C.TRACK_TYPE_VIDEO) "Приставка не умеет показывать такую картинку" else "Приставка не умеет играть такой звук", type == C.TRACK_TYPE_AUDIO)
            }
            override fun onPlaybackStateChanged(s: Int) {
                to.waiting(s == Player.STATE_BUFFERING)
                if (s == Player.STATE_ENDED && !over) { over = true; to.ended() }
            }
            override fun onPlayWhenReadyChanged(on: Boolean, r: Int) = to.going()
            override fun onPlayerError(e: PlaybackException) {
                Log.w(TAG, "cannot play ${e.errorCodeName}", e)
                fail(e.errorCodeName, e.errorCode in 5000..5999 || e.cause is StuckPlayerException)
            }
        })
        view.player = p
        p.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
        if (from > 0) p.seekTo(from)
        p.setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
        p.prepare()
    }

    // The listener releases this player, which must not happen inside its own call.
    private fun fail(why: String, sound: Boolean) {
        if (over) return
        over = true
        android.os.Handler(android.os.Looper.getMainLooper()).post { to.failed(why, sound) }
    }

    val position get() = p.currentPosition
    val duration get() = p.duration.coerceAtLeast(0)
    /** The person wants the film to go on (it may still be loading). */
    var going: Boolean
        get() = p.playWhenReady
        set(on) { p.playWhenReady = on }
    fun seek(to: Long) = p.seekTo(to)

    fun tracks(text: Boolean): List<Track> {
        val type = if (text) C.TRACK_TYPE_TEXT else C.TRACK_TYPE_AUDIO
        return p.currentTracks.groups.filter { it.type == type }.flatMap { g -> List(g.length) { i ->
            Track(describe(g.getTrackFormat(i), text) + if (g.isTrackSupported(i)) "" else " (не поддерживается)", g.isTrackSelected(i)) {
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type, false)
                    .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
            }
        } }
    }

    fun subtitlesOff() {
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }

    fun log() {
        val c = p.videoDecoderCounters
        Log.i(TAG, "exo at ${p.currentPosition / 1000}s state ${p.playbackState} buffer ${p.totalBufferedDuration / 1000}s shown ${c?.renderedOutputBufferCount} dropped ${c?.droppedBufferCount}")
    }

    fun release() { over = true; p.release() }
}

@OptIn(UnstableApi::class)
private fun describe(f: Format, text: Boolean): String {
    val l = f.language?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale("ru")).replaceFirstChar { c -> c.uppercase() } } ?: "Язык не указан"
    val kind = when (f.sampleMimeType ?: f.codecs) {
        "audio/true-hd" -> "Dolby TrueHD"; "audio/ac3" -> "Dolby Digital"; "audio/eac3" -> "Dolby Digital Plus"; "audio/eac3-joc" -> "Dolby Atmos"
        "audio/vnd.dts" -> "DTS"; "audio/vnd.dts.hd" -> "DTS-HD"; "audio/mp4a-latm" -> "AAC"; "audio/flac" -> "FLAC"; else -> ""
    }
    val ch = when (f.channelCount) { 1 -> "моно"; 2 -> "стерео"; 6 -> "5.1"; 8 -> "7.1"; else -> "" }
    val forced = if (text && f.selectionFlags and C.SELECTION_FLAG_FORCED != 0) "только надписи" else ""
    return listOf(l, f.label ?: "", if (text) "" else kind, if (text) "" else ch, forced).filter { it.isNotEmpty() }.distinct().joinToString("  ·  ")
}
