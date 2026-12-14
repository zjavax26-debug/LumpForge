package com.lumpforge.addon.tinysoundfont

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.max

/** Streams the TinySoundFont JNI renderer to Android's native PCM output. */
internal class TinySoundFontPlayer(soundFontPath: String, midiPath: String) {
    companion object {
        private const val RATE = 44_100
        private const val FRAMES = 512
        init { System.loadLibrary("tinysoundfont_jni") }
    }
    private external fun nativeCreate(sf2: String, midi: String, rate: Int): Long
    private external fun nativeRender(handle: Long, output: ShortArray): Int
    private external fun nativeDestroy(handle: Long)

    private val handle = nativeCreate(soundFontPath,midiPath,RATE).also {
        check(it != 0L) { "TinySoundFont no pudo inicializar el SoundFont o leer el archivo MIDI." }
    }
    private val track: AudioTrack = try {
        val min = AudioTrack.getMinBufferSize(RATE,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT)
        check(min > 0) { "Android no ofrece un búfer de audio estéreo compatible." }
        val out = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(max(min,FRAMES*4))
            .setTransferMode(AudioTrack.MODE_STREAM).build()
        if(out.state!=AudioTrack.STATE_INITIALIZED) {
            out.release()
            throw IllegalStateException("Android no pudo inicializar la salida de audio.")
        }
        out
    } catch(error:Exception) {
        nativeDestroy(handle)
        throw error
    }

    private val lock=java.lang.Object()
    @Volatile private var stopped=false
    @Volatile private var paused=false
    @Volatile var isPlaying=false
        private set
    @Volatile var errorMessage:String?=null
        private set
    private var worker:Thread?=null
    private var released=false

    fun play() {
        synchronized(lock) {
            check(!released) { "El reproductor TinySoundFont ya está cerrado." }
            if(worker==null) {
                stopped=false; paused=false; errorMessage=null; isPlaying=true
                track.play()
                worker=Thread(::renderLoop,"LumpForge-TinySoundFont").apply { isDaemon=true; start() }
            } else if(paused) {
                paused=false; track.play(); lock.notifyAll()
            }
        }
    }
    fun pause() {
        synchronized(lock) {
            if(!released && worker!=null && isPlaying) { paused=true; track.pause() }
        }
    }
    fun resume()=play()

    private fun renderLoop() {
        val buffer=ShortArray(FRAMES*2)
        try {
            while(true) {
                synchronized(lock) {
                    while(paused && !stopped) lock.wait()
                    if(stopped) break
                }
                val frames=nativeRender(handle,buffer)
                if(frames<=0) break
                var offset=0
                val length=frames*2
                while(offset<length) {
                    synchronized(lock) {
                        while(paused && !stopped) lock.wait()
                        if(stopped) break
                    }
                    if(stopped) break
                    val count=track.write(buffer,offset,length-offset,AudioTrack.WRITE_BLOCKING)
                    if(count<0) throw IllegalStateException("AudioTrack.write devolvió "+count)
                    if(count==0) Thread.sleep(4) else offset+=count
                }
                if(stopped) break
            }
        } catch(interrupted:InterruptedException) {
            Thread.currentThread().interrupt()
        } catch(error:Exception) {
            errorMessage=error.localizedMessage ?: error.javaClass.simpleName
        } finally {
            synchronized(lock) { isPlaying=false; paused=false; worker=null; lock.notifyAll() }
        }
    }

    fun stop() {
        val thread:Thread?
        synchronized(lock) {
            if(released) return
            stopped=true; paused=false; thread=worker; lock.notifyAll()
        }
        runCatching { track.pause() }; runCatching { track.flush() }; runCatching { track.stop() }
        if(thread!=null && thread!==Thread.currentThread()) {
            thread.interrupt()
            runCatching { thread.join() }
        }
        synchronized(lock) { if(released) return; released=true }
        nativeDestroy(handle)
        runCatching { track.release() }
        isPlaying=false
    }
    fun close()=stop()
}
