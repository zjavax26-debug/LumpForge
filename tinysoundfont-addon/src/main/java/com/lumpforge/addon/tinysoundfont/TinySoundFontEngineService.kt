package com.lumpforge.addon.tinysoundfont

import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream

private object EngineProtocol {
    const val PLAY=1; const val PAUSE=2; const val RESUME=3; const val STOP=4; const val PING=5
    const val STARTED=101; const val PAUSED=102; const val STOPPED=103; const val COMPLETED=104
    const val PROGRESS=106; const val PONG=107; const val ERROR=199
    const val MIDI_FD="audioengine.midi.fd"; const val SF2_FD="audioengine.sf2.fd"
    const val MESSAGE="audioengine.message"
}
private data class PlayFiles(val midi:ParcelFileDescriptor,val sf2:ParcelFileDescriptor)

class TinySoundFontEngineService:Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val mutex=Mutex()
    @Volatile private var active: TinySoundFontPlayer?=null
    @Volatile private var midiFile:File?=null
    @Volatile private var sf2File:File?=null
    @Volatile private var paused=false
    private var monitorJob:Job?=null
    companion object { private const val TAG="LumpForgeTinySoundFont" }

    private val messenger by lazy {
        Messenger(Handler(Looper.getMainLooper()) { msg ->
            val reply=msg.replyTo
            if(!runCatching { trusted(msg.sendingUid) }.getOrDefault(false)) {
                send(reply,EngineProtocol.ERROR,"Acceso denegado: la firma del cliente no coincide.")
                return@Handler true
            }
            when(msg.what) {
                EngineProtocol.PING -> send(reply,EngineProtocol.PONG,"Canal Messenger confirmado; firma verificada.")
                EngineProtocol.PLAY -> {
                    val files=try { readFiles(msg) } catch(e:Exception) {
                        send(reply,EngineProtocol.ERROR,"No se pudieron extraer MIDI y .sf2: "+
                            (e.localizedMessage ?: e.javaClass.simpleName))
                        return@Handler true
                    }
                    send(reply,EngineProtocol.PROGRESS,"TinySoundFont recibió MIDI y SoundFont.")
                    scope.launch { play(files,reply) }
                }
                EngineProtocol.PAUSE -> scope.launch { pause(reply) }
                EngineProtocol.RESUME -> scope.launch { resume(reply) }
                EngineProtocol.STOP -> scope.launch { stop(reply) }
                else -> send(reply,EngineProtocol.ERROR,"Comando desconocido: "+msg.what)
            }
            true
        })
    }
    override fun onBind(intent:Intent?):IBinder=messenger.binder
    private fun trusted(uid:Int)=uid>=0 &&
        packageManager.checkSignatures(Process.myUid(),uid)==PackageManager.SIGNATURE_MATCH

    private fun readFiles(msg:Message):PlayFiles {
        var midi:ParcelFileDescriptor?=null; var sf2:ParcelFileDescriptor?=null
        try {
            val data=msg.data.apply { classLoader=ParcelFileDescriptor::class.java.classLoader }
            @Suppress("DEPRECATION") midi=data.getParcelable<ParcelFileDescriptor>(EngineProtocol.MIDI_FD)
            @Suppress("DEPRECATION") sf2=data.getParcelable<ParcelFileDescriptor>(EngineProtocol.SF2_FD)
            require(midi!=null) { "LumpForge no envió el archivo MIDI." }
            require(sf2!=null) { "TinySoundFont necesita un SoundFont .sf2." }
            return PlayFiles(requireNotNull(midi),requireNotNull(sf2))
        } catch(e:Exception) {
            runCatching { midi?.close() }; runCatching { sf2?.close() }; throw e
        }
    }

    private suspend fun play(files:PlayFiles,reply:Messenger?) {
        if(reply==null) {
            runCatching { files.midi.close() }; runCatching { files.sf2.close() }; return
        }
        var stage="copiando archivos"
        try {
            val instance=mutex.withLock {
                monitorJob?.cancel(); monitorJob=null; releaseLocked()
                val midi=File(cacheDir,"lumpforge-tinysoundfont.mid")
                val sf2=File(cacheDir,"lumpforge-tinysoundfont.sf2")
                midiFile=midi; sf2File=sf2
                stage="copiando MIDI"; send(reply,EngineProtocol.PROGRESS,"Copiando secuencia MIDI.")
                copy(files.midi,midi); require(midi.length()>=14L) { "El MIDI está incompleto." }
                stage="copiando SoundFont"; send(reply,EngineProtocol.PROGRESS,"Copiando SoundFont .sf2.")
                copy(files.sf2,sf2); require(sf2.length()>=12L) { "El SoundFont está incompleto." }
                stage="cargando TinySoundFont y AudioTrack"
                send(reply,EngineProtocol.PROGRESS,"Cargando banco de sonidos y preparando audio estéreo.")
                val p=TinySoundFontPlayer(sf2.absolutePath,midi.absolutePath)
                active=p; paused=false; stage="iniciando reproducción"; p.play(); p
            }
            monitor(instance,reply)
            send(reply,EngineProtocol.STARTED)
        } catch(e:Throwable) {
            if(e is VirtualMachineError || e is ThreadDeath) throw e
            runCatching { mutex.withLock { monitorJob?.cancel(); monitorJob=null; releaseLocked() } }
            send(reply,EngineProtocol.ERROR,"Fallo al "+stage+": "+
                (e.localizedMessage ?: e.javaClass.simpleName))
        } finally {
            runCatching { files.midi.close() }; runCatching { files.sf2.close() }
        }
    }
    private suspend fun pause(reply:Messenger?) {
        try { mutex.withLock {
            val p=active ?: throw IllegalStateException("No hay una pista cargada.")
            p.pause(); paused=true
        }; send(reply,EngineProtocol.PAUSED) }
        catch(e:Exception) { send(reply,EngineProtocol.ERROR,e.localizedMessage) }
    }
    private suspend fun resume(reply:Messenger?) {
        try { mutex.withLock {
            val p=active ?: throw IllegalStateException("No hay una pista cargada.")
            p.resume(); paused=false
        }; send(reply,EngineProtocol.STARTED) }
        catch(e:Exception) { send(reply,EngineProtocol.ERROR,e.localizedMessage) }
    }
    private suspend fun stop(reply:Messenger?) {
        mutex.withLock { monitorJob?.cancel(); monitorJob=null; releaseLocked() }
        send(reply,EngineProtocol.STOPPED)
    }
    private fun monitor(instance:TinySoundFontPlayer,reply:Messenger) {
        monitorJob?.cancel()
        monitorJob=scope.launch {
            delay(250)
            while(isActive) {
                val state=mutex.withLock {
                    when { active!==instance -> 0; paused || instance.isPlaying -> 1; else -> 2 }
                }
                if(state==0) break
                if(state==2) {
                    val outcome=mutex.withLock {
                        if(active===instance && !paused && !instance.isPlaying) {
                            val failure=instance.errorMessage; releaseLocked(); true to failure
                        } else false to null
                    }
                    if(outcome.first) {
                        if(outcome.second!=null) send(reply,EngineProtocol.ERROR,
                            "TinySoundFont interrumpió la reproducción: "+outcome.second)
                        else send(reply,EngineProtocol.COMPLETED)
                        break
                    }
                }
                delay(180)
            }
        }
    }
    private fun copy(source:ParcelFileDescriptor,target:File) {
        ParcelFileDescriptor.AutoCloseInputStream(source).use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output,64*1024); output.fd.sync() }
        }
    }
    private fun releaseLocked() {
        val p=active; active=null
        if(p!=null) runCatching { p.stop() }
        midiFile?.delete(); midiFile=null; sf2File?.delete(); sf2File=null; paused=false
    }
    private fun send(target:Messenger?,event:Int,detail:String?=null) {
        if(target==null) return
        runCatching {
            val m=Message.obtain(null,event)
            if(detail!=null) m.data=Bundle().apply { putString(EngineProtocol.MESSAGE,detail) }
            target.send(m)
        }.onFailure { Log.e(TAG,"No se pudo enviar evento "+event,it) }
    }
    override fun onDestroy() {
        monitorJob?.cancel(); monitorJob=null; scope.cancel()
        runCatching {
            active?.stop(); active=null
            midiFile?.delete(); midiFile=null; sf2File?.delete(); sf2File=null; paused=false
        }
        super.onDestroy()
    }
}
