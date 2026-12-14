package com.lumpforge.addon.libadlmidi

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.max

/** Streams libADLMIDI stereo PCM output into Android AudioTrack. */
internal class LibAdlMidiPlayer(midiPath: String) {
    companion object {
        private const val RATE = 44_100
        private const val SAMPLE_COUNT = 2_048 // Interleaved stereo shorts: 1,024 frames.
        init { System.loadLibrary("libadlmidi_jni") }
    }

    private external fun nativeCreate(midiPath: String, sampleRate: Int): Long
    private external fun nativeRender(handle: Long, output: ShortArray): Int
    private external fun nativeDestroy(handle: Long)

    private val handle = nativeCreate(midiPath, RATE).also {
        check(it != 0L) {
            "libADLMIDI no pudo abrir el archivo MIDI ni inicializar el emulador OPL3."
        }
    }

    private val track: AudioTrack = try {
        val minimum = AudioTrack.getMinBufferSize(
            RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        check(minimum > 0) { "Android no ofrece un búfer de audio estéreo compatible." }

        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(max(minimum, SAMPLE_COUNT * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also { output ->
                if (output.state != AudioTrack.STATE_INITIALIZED) {
                    output.release()
                    throw IllegalStateException("Android no pudo inicializar la salida de audio.")
                }
            }
    } catch (error: Exception) {
        nativeDestroy(handle)
        throw error
    }

    private val lock = Object()
    @Volatile private var stopped = false
    @Volatile private var paused = false
    @Volatile var isPlaying = false
        private set
    @Volatile var errorMessage: String? = null
        private set

    private var worker: Thread? = null
    private var released = false

    fun play() {
        synchronized(lock) {
            check(!released) { "El reproductor libADLMIDI ya está cerrado." }
            if (worker == null) {
                stopped = false
                paused = false
                errorMessage = null
                isPlaying = true
                track.play()
                worker = Thread(::renderLoop, "LumpForge-libADLMIDI").apply {
                    isDaemon = true
                    start()
                }
            } else if (paused) {
                paused = false
                track.play()
                lock.notifyAll()
            }
        }
    }

    fun pause() {
        synchronized(lock) {
            if (!released && worker != null && isPlaying && !paused) {
                paused = true
                track.pause()
            }
        }
    }

    fun resume() = play()

    private fun renderLoop() {
        val buffer = ShortArray(SAMPLE_COUNT)
        try {
            while (true) {
                synchronized(lock) {
                    while (paused && !stopped) lock.wait()
                    if (stopped) break
                }

                val sampleCount = nativeRender(handle, buffer)
                if (sampleCount <= 0) break
                check(sampleCount <= buffer.size && sampleCount % 2 == 0) {
                    "libADLMIDI devolvió un bloque PCM estéreo inválido."
                }

                var offset = 0
                while (offset < sampleCount) {
                    synchronized(lock) {
                        while (paused && !stopped) lock.wait()
                        if (stopped) break
                    }
                    if (stopped) break

                    val written = track.write(
                        buffer,
                        offset,
                        sampleCount - offset,
                        AudioTrack.WRITE_BLOCKING
                    )
                    if (written < 0) {
                        throw IllegalStateException("AudioTrack.write devolvió " + written + ".")
                    }
                    if (written == 0) Thread.sleep(4) else offset += written
                }

                if (stopped) break
            }
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (error: Exception) {
            errorMessage = error.localizedMessage ?: error.javaClass.simpleName
        } finally {
            synchronized(lock) {
                isPlaying = false
                paused = false
                worker = null
                lock.notifyAll()
            }
        }
    }

    fun stop() {
        val thread: Thread?
        synchronized(lock) {
            if (released) return
            stopped = true
            paused = false
            thread = worker
            lock.notifyAll()
        }

        runCatching { track.pause() }
        runCatching { track.flush() }
        runCatching { track.stop() }

        if (thread != null && thread !== Thread.currentThread()) {
            thread.interrupt()
            runCatching { thread.join() }
        }

        synchronized(lock) {
            if (released) return
            released = true
        }
        nativeDestroy(handle)
        runCatching { track.release() }
        isPlaying = false
    }

    fun close() = stop()
}
