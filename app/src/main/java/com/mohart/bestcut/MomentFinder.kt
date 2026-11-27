package com.mohart.bestcut

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One analysed slice of a source video. */
class Window(val clip: Int, val startMs: Long, val stepMs: Long) {
    var audio = Float.NaN   // loudness in dB (NaN = no audio track)
    var motion = 0f         // change versus previous sample
    var sharp = 0f          // edge energy (blurry shots score low)
    var bright = 0.5f       // 0..1 average brightness
    var score = 0f
}

class Analysis(val uris: List<Uri>, val durations: LongArray, val windows: List<Window>)

object MomentFinder {

    /**
     * Scans every video: loudness (speech, laughter, cheering), visual change,
     * sharpness and exposure, sampled about once per second.
     */
    suspend fun analyze(
        context: Context,
        uris: List<Uri>,
        onProgress: (Float) -> Unit
    ): Analysis = withContext(Dispatchers.Default) {
        val wins = ArrayList<Window>()
        val durations = LongArray(uris.size)

        for ((ci, uri) in uris.withIndex()) {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(context, uri)
                val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                durations[ci] = dur
                if (dur <= 0L) continue

                val step = max(1000L, dur / 150L)
                val n = max(1, (dur / step).toInt())
                val audio = audioLevels(context, uri, step, n) { isActive }

                var prev: FloatArray? = null
                for (i in 0 until n) {
                    ensureActive()
                    val w = Window(ci, i * step, step)
                    w.audio = audio[i]
                    val t = i * step + step / 2
                    val bmp = mmr.getScaledFrameAtTime(
                        t * 1000L, MediaMetadataRetriever.OPTION_CLOSEST, 80, 80
                    )
                    if (bmp != null) {
                        val l = luma(bmp)
                        bmp.recycle()
                        var sum = 0f
                        for (v in l) sum += v
                        w.bright = sum / l.size / 255f
                        w.sharp = edgeEnergy(l, 80)
                        val p = prev
                        if (p != null && p.size == l.size) {
                            var d = 0f
                            for (k in l.indices) d += abs(l[k] - p[k])
                            w.motion = d / l.size
                        }
                        prev = l
                    }
                    wins.add(w)
                    onProgress((ci + (i + 1f) / n) / uris.size)
                }
            } catch (e: Exception) {
                // Skip unreadable clips instead of failing the whole run.
            } finally {
                mmr.release()
            }
        }

        // Normalise across all footage together, then score.
        val a = norm(wins.map { it.audio })
        val m = norm(wins.map { it.motion })
        val s = norm(wins.map { it.sharp })
        for (i in wins.indices) {
            val w = wins[i]
            val expo = (1f - abs(w.bright - 0.5f) * 1.6f).coerceIn(0.25f, 1f)
            w.score = (0.42f * a[i] + 0.33f * m[i] + 0.25f * s[i]) * expo
        }
        Analysis(uris, durations, wins)
    }

    /** Picks the strongest non-overlapping moments until the target length is reached. */
    fun pick(a: Analysis, targetMs: Long): List<Moment> {
        val wins = a.windows
        if (wins.isEmpty()) return emptyList()

        val smooth = FloatArray(wins.size) { i ->
            val w = wins[i]
            val l = wins.getOrNull(i - 1)?.takeIf { it.clip == w.clip }?.score ?: w.score
            val r = wins.getOrNull(i + 1)?.takeIf { it.clip == w.clip }?.score ?: w.score
            0.25f * l + 0.5f * w.score + 0.25f * r
        }

        val chosen = ArrayList<Moment>()
        var total = 0L
        var nextId = 0
        for (idx in wins.indices.sortedByDescending { smooth[it] }) {
            if (total >= targetMs) break
            val w = wins[idx]
            val dur = a.durations[w.clip]
            val len = min(dur, min(6000L, max(3500L, w.stepMs)))
            val center = w.startMs + w.stepMs / 2
            val start = (center - len / 2).coerceIn(0L, max(0L, dur - len))
            val end = start + len
            val overlaps = chosen.any { it.clipIndex == w.clip && start < it.endMs && end > it.startMs }
            if (overlaps) continue
            chosen.add(Moment(nextId++, w.clip, a.uris[w.clip], start, end, smooth[idx].coerceIn(0f, 1f)))
            total += len
        }
        val sorted = chosen.sortedWith(compareBy({ it.clipIndex }, { it.startMs }))
        return sorted.mapIndexed { i, mo -> mo.copy(id = i) }
    }

    private fun luma(bmp: Bitmap): FloatArray {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        return FloatArray(w * h) {
            val p = px[it]
            0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)
        }
    }

    private fun edgeEnergy(l: FloatArray, w: Int): Float {
        var e = 0f
        var c = 0
        for (i in 0 until l.size - w - 1) {
            e += abs(l[i + 1] - l[i]) + abs(l[i + w] - l[i])
            c++
        }
        return if (c > 0) e / c else 0f
    }

    /** Robust min-max (5th to 95th percentile) to 0..1. NaN becomes neutral 0.5. */
    private fun norm(v: List<Float>): List<Float> {
        val ok = v.filter { !it.isNaN() }.sorted()
        if (ok.isEmpty()) return v.map { 0.5f }
        val lo = ok[(ok.size * 0.05f).toInt().coerceIn(0, ok.size - 1)]
        val hi = ok[(ok.size * 0.95f).toInt().coerceIn(0, ok.size - 1)]
        if (hi - lo < 1e-6f) return v.map { 0.5f }
        return v.map { if (it.isNaN()) 0.5f else ((it - lo) / (hi - lo)).coerceIn(0f, 1f) }
    }

    /** Decodes the audio track to PCM and returns loudness in dB for each window. */
    private fun audioLevels(
        context: Context,
        uri: Uri,
        stepMs: Long,
        n: Int,
        isActive: () -> Boolean
    ): FloatArray {
        val out = FloatArray(n) { Float.NaN }
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var track = -1
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("audio/")) { track = i; break }
            }
            if (track < 0) return out
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(format, null, null, 0)
            c.start()

            val sums = DoubleArray(n)
            val counts = LongArray(n)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone && isActive()) {
                if (!inputDone) {
                    val ii = c.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val buf = c.getInputBuffer(ii)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            c.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(ii, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val oi = c.dequeueOutputBuffer(info, 10_000)
                if (oi >= 0) {
                    val bb = c.getOutputBuffer(oi)
                    if (bb != null && info.size > 0) {
                        bb.position(info.offset)
                        bb.limit(info.offset + info.size)
                        val sb = bb.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val w = ((info.presentationTimeUs / 1000L) / stepMs).toInt().coerceIn(0, n - 1)
                        var acc = 0.0
                        var cnt = 0
                        var k = 0
                        val total = sb.remaining()
                        while (k < total) {
                            val v = sb.get(k).toDouble()
                            acc += v * v
                            cnt++
                            k += 6
                        }
                        sums[w] += acc
                        counts[w] += cnt.toLong()
                    }
                    c.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            for (i in 0 until n) {
                out[i] = if (counts[i] > 0) {
                    val rms = sqrt(sums[i] / counts[i]) / 32768.0
                    (20.0 * log10(max(rms, 1e-4))).toFloat()
                } else -80f
            }
        } catch (e: Exception) {
            // No usable audio: leave NaN so scoring treats it as neutral.
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            extractor.release()
        }
        return out
    }
}
