/**
 * Suion, a modified version of Convx (2026)
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.playback.audio

import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Bass and treble level of the music that is currently audible, each 0..1.
 *
 * The audio thread measures 10 ms blocks before they enter the output buffer, so a block is
 * heard a little later than it is measured. [advance] moves a play head through the measured
 * blocks in real time, which keeps the picture close to the sound.
 */
object SuionPulse {
    var bass by mutableFloatStateOf(0f)
        private set
    var treble by mutableFloatStateOf(0f)
        private set

    @Volatile private var current: SuionPulseTap? = null
    private var lastFrame = 0L

    /** Call once per frame from the UI thread. */
    fun advance(now: Long, playing: Boolean) {
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1e9f).coerceIn(0f, 0.1f)
        val gap = if (lastFrame == 0L) 0L else now - lastFrame
        lastFrame = now
        val tap = current
        if (playing && tap != null) tap.advance(gap)
        bass = follow(bass, if (playing && tap != null) tap.bass() else 0f, dt, 0.22f)
        treble = follow(treble, if (playing && tap != null) tap.treble() else 0f, dt, 0.14f)
    }

    /** The player that keeps writing is the audible one; a preloaded track stalls once its buffer is full. */
    internal fun report(tap: SuionPulseTap, now: Long) {
        val active = current
        if (active === tap) return
        if (active == null || now - active.lastWrite > SWITCH_AFTER_NANOS) current = tap
    }

    private fun follow(value: Float, target: Float, dt: Float, release: Float): Float {
        val time = if (target > value) 0.025f else release
        val next = value + (target - value) * (1f - exp(-dt / time))
        return if (next < 0.002f) 0f else next.coerceAtMost(1f)
    }

    private const val SWITCH_AFTER_NANOS = 1_200_000_000L
}

/** Creates one tap per player; the audio itself passes through unchanged. */
@OptIn(UnstableApi::class)
fun createSuionPulseProcessor(): AudioProcessor = TeeAudioProcessor(SuionPulseTap())

@OptIn(UnstableApi::class)
internal class SuionPulseTap : TeeAudioProcessor.AudioBufferSink {
    private val bassLevels = FloatArray(BLOCKS)
    private val trebleLevels = FloatArray(BLOCKS)
    @Volatile private var written = 0L
    @Volatile private var restart = true
    @Volatile var lastWrite = 0L
        private set

    // Audio thread only.
    private var channels = 0
    private var supported = false
    private var blockFrames = 441
    private var lowGain = 0f
    private var midGain = 0f
    private var low1 = 0f
    private var low2 = 0f
    private var mid = 0f
    private var bassSum = 0f
    private var trebleSum = 0f
    private var frames = 0
    private var bassPeak = PEAK_FLOOR
    private var treblePeak = PEAK_FLOOR

    // UI thread only.
    private var head = 0.0

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        supported = encoding == C.ENCODING_PCM_16BIT && sampleRateHz > 0 && channelCount > 0
        channels = channelCount
        if (!supported) return
        blockFrames = max(1, sampleRateHz / BLOCKS_PER_SECOND)
        lowGain = 1f - exp((-2.0 * PI * 140.0 / sampleRateHz).toFloat())
        midGain = 1f - exp((-2.0 * PI * 5000.0 / sampleRateHz).toFloat())
        low1 = 0f
        low2 = 0f
        mid = 0f
        bassSum = 0f
        trebleSum = 0f
        frames = 0
        restart = true
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!supported) return
        val now = System.nanoTime()
        lastWrite = now
        SuionPulse.report(this, now)
        val pcm = buffer.duplicate().order(ByteOrder.nativeOrder())
        val frameBytes = channels * Short.SIZE_BYTES
        while (pcm.remaining() >= frameBytes) {
            var sum = 0
            repeat(channels) { sum += pcm.short.toInt() }
            val sample = sum / (32768f * channels)
            low1 += (sample - low1) * lowGain
            low2 += (low1 - low2) * lowGain
            mid += (sample - mid) * midGain
            val high = sample - mid
            bassSum += low2 * low2
            trebleSum += high * high
            if (++frames >= blockFrames) endBlock()
        }
    }

    private fun endBlock() {
        val bass = sqrt(bassSum / frames)
        val treble = sqrt(trebleSum / frames)
        // Slowly falling peaks, so quiet songs move the glass as much as loud ones.
        bassPeak = max(max(bass, bassPeak * PEAK_FALL), PEAK_FLOOR)
        treblePeak = max(max(treble, treblePeak * PEAK_FALL), PEAK_FLOOR)
        val b = bass / bassPeak
        val t = treble / treblePeak
        val index = (written % BLOCKS).toInt()
        bassLevels[index] = b * b
        trebleLevels[index] = t * t
        written++
        bassSum = 0f
        trebleSum = 0f
        frames = 0
    }

    fun advance(gapNanos: Long) {
        val end = written
        if (restart) {
            // After a start or seek, playback begins with the first new block.
            restart = false
            head = (end - TYPICAL_LEAD).coerceAtLeast(0L).toDouble()
        }
        head += gapNanos / 1e9 * BLOCKS_PER_SECOND
        if (head > end) head = end.toDouble()
        if (end - head > MAX_LEAD) head = (end - TYPICAL_LEAD).toDouble()
    }

    fun bass() = read(bassLevels)

    fun treble() = read(trebleLevels)

    private fun read(levels: FloatArray): Float {
        val end = written
        val block = head.toLong().coerceIn((end - BLOCKS + 1).coerceAtLeast(0L), (end - 1).coerceAtLeast(0L))
        return if (end == 0L) 0f else levels[(block % BLOCKS).toInt()]
    }

    private companion object {
        const val BLOCKS_PER_SECOND = 100
        const val BLOCKS = 512
        const val TYPICAL_LEAD = 30L
        const val MAX_LEAD = 150L
        const val PEAK_FLOOR = 0.004f
        const val PEAK_FALL = 0.9992f
    }
}
