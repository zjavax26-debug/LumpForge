package com.lumpforge.addon.libadlmidi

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
    const val CMD_PLAY = 1
    const val CMD_PAUSE = 2
    const val CMD_RESUME = 3
    const val CMD_STOP = 4
    const val CMD_PING = 5
    const val EVENT_STARTED = 101
    const val EVENT_PAUSED = 102
    const val EVENT_STOPPED = 103
    const val EVENT_COMPLETED = 104
    const val EVENT_PROGRESS = 106
    const val EVENT_PONG = 107
    const val EVENT_ERROR = 199
    const val KEY_MIDI_FD = "audioengine.midi.fd"
    const val KEY_MESSAGE = "audioengine.message"
}

class LibAdlMidiEngineService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val operationMutex = Mutex()

    @Volatile private var activePlayer: LibAdlMidiPlayer? = null
    @Volatile private var activeMidiFile: File? = null
    @Volatile private var playbackPaused = false
    private var completionMonitor: Job? = null

    companion object {
        private const val TAG = "LumpForge-libADLMIDI"
    }

    private val incomingMessenger by lazy {
        Messenger(Handler(Looper.getMainLooper()) { message ->
            // Android recycles Message after dispatch. Snapshot and extract data first.
            val command = message.what
            val replyTo = message.replyTo
            val senderUid = message.sendingUid

            val trusted = runCatching { isTrustedClient(senderUid) }.getOrDefault(false)
            if (!trusted) {
                sendEvent(
                    replyTo,
                    EngineProtocol.EVENT_ERROR,
                    "Acceso denegado: la firma de LumpForge no coincide con la del complemento."
                )
                return@Handler true
            }

            when (command) {
                EngineProtocol.CMD_PING -> sendEvent(
                    replyTo,
                    EngineProtocol.EVENT_PONG,
                    "Canal Messenger confirmado; certificado de firma verificado."
                )
                EngineProtocol.CMD_PLAY -> {
                    val midiDescriptor = try {
                        readMidiDescriptor(message)
                    } catch (error: Exception) {
                        sendEvent(
                            replyTo,
                            EngineProtocol.EVENT_ERROR,
                            "No se pudo extraer el archivo MIDI: " +
                                (error.localizedMessage ?: error.javaClass.simpleName)
                        )
                        return@Handler true
                    }
                    sendProgress(replyTo, "libADLMIDI recibió el archivo MIDI.")
                    scope.launch { handlePlay(midiDescriptor, replyTo) }
                }
                EngineProtocol.CMD_PAUSE -> scope.launch { handlePause(replyTo) }
                EngineProtocol.CMD_RESUME -> scope.launch { handleResume(replyTo) }
                EngineProtocol.CMD_STOP -> scope.launch { handleStop(replyTo) }
                else -> sendEvent(
                    replyTo,
                    EngineProtocol.EVENT_ERROR,
                    "libADLMIDI recibió un comando desconocido: " + command + "."
                )
            }
            true
        })
    }

    override fun onBind(intent: Intent?): IBinder = incomingMessenger.binder

    private fun isTrustedClient(sendingUid: Int): Boolean {
        if (sendingUid < 0) return false
        return packageManager.checkSignatures(
            Process.myUid(),
            sendingUid
        ) == PackageManager.SIGNATURE_MATCH
    }

    private fun readMidiDescriptor(message: Message): ParcelFileDescriptor {
        val data = message.data.apply {
            classLoader = ParcelFileDescriptor::class.java.classLoader
        }
        @Suppress("DEPRECATION")
        val descriptor = data.getParcelable<ParcelFileDescriptor>(EngineProtocol.KEY_MIDI_FD)
        return requireNotNull(descriptor) { "LumpForge no envió el descriptor MIDI." }
    }

    private suspend fun handlePlay(
        midiDescriptor: ParcelFileDescriptor,
        replyTo: Messenger?
    ) {
        if (replyTo == null) {
            runCatching { midiDescriptor.close() }
            return
        }

        var stage = "preparando el descriptor MIDI"
        try {
            val player = operationMutex.withLock {
                completionMonitor?.cancel()
                completionMonitor = null
                releaseCurrentLocked()

                val midiFile = File(cacheDir, "lumpforge-libadlmidi-input.mid")
                activeMidiFile = midiFile

                stage = "copiando el archivo MIDI al almacenamiento privado"
                sendProgress(replyTo, "Copiando la secuencia MIDI al almacenamiento privado.")
                copyDescriptor(midiDescriptor, midiFile)
                require(midiFile.length() >= 14L) {
                    "El archivo MIDI recibido está vacío o incompleto."
                }

                stage = "inicializando libADLMIDI y la salida de audio"
                sendProgress(
                    replyTo,
                    "MIDI copiado (" + (midiFile.length() / 1024) +
                        " KB). Inicializando OPL3 y AudioTrack estéreo."
                )
                val createdPlayer = LibAdlMidiPlayer(midiFile.absolutePath)
                activePlayer = createdPlayer
                playbackPaused = false

                stage = "iniciando reproducción OPL3"
                sendProgress(replyTo, "Motor OPL3 listo. Iniciando la secuencia MIDI.")
                createdPlayer.play()
                createdPlayer
            }

            startCompletionMonitor(player, replyTo)
            sendEvent(replyTo, EngineProtocol.EVENT_STARTED)
        } catch (error: Throwable) {
            if (error is VirtualMachineError || error is ThreadDeath) throw error
            runCatching {
                operationMutex.withLock {
                    completionMonitor?.cancel()
                    completionMonitor = null
                    releaseCurrentLocked()
                }
            }
            sendEvent(
                replyTo,
                EngineProtocol.EVENT_ERROR,
                "Fallo al " + stage + ": " +
                    (error.localizedMessage ?: error.javaClass.simpleName) + "."
            )
        } finally {
            runCatching { midiDescriptor.close() }
        }
    }

    private suspend fun handlePause(replyTo: Messenger?) {
        try {
            operationMutex.withLock {
                val player = activePlayer
                    ?: throw IllegalStateException("No hay una pista libADLMIDI cargada.")
                player.pause()
                playbackPaused = true
            }
            sendEvent(replyTo, EngineProtocol.EVENT_PAUSED)
        } catch (error: Exception) {
            sendEvent(replyTo, EngineProtocol.EVENT_ERROR, error.localizedMessage)
        }
    }

    private suspend fun handleResume(replyTo: Messenger?) {
        try {
            operationMutex.withLock {
                val player = activePlayer
                    ?: throw IllegalStateException("No hay una pista libADLMIDI cargada.")
                player.resume()
                playbackPaused = false
            }
            sendEvent(replyTo, EngineProtocol.EVENT_STARTED)
        } catch (error: Exception) {
            sendEvent(replyTo, EngineProtocol.EVENT_ERROR, error.localizedMessage)
        }
    }

    private suspend fun handleStop(replyTo: Messenger?) {
        operationMutex.withLock {
            completionMonitor?.cancel()
            completionMonitor = null
            releaseCurrentLocked()
        }
        sendEvent(replyTo, EngineProtocol.EVENT_STOPPED)
    }

    private fun startCompletionMonitor(
        player: LibAdlMidiPlayer,
        replyTo: Messenger
    ) {
        completionMonitor?.cancel()
        completionMonitor = scope.launch {
            delay(250)
            while (isActive) {
                val state = operationMutex.withLock {
                    when {
                        activePlayer !== player -> 0
                        playbackPaused || player.isPlaying -> 1
                        else -> 2
                    }
                }
                if (state == 0) break

                if (state == 2) {
                    val outcome = operationMutex.withLock {
                        if (activePlayer === player && !playbackPaused && !player.isPlaying) {
                            val error = player.errorMessage
                            releaseCurrentLocked()
                            true to error
                        } else {
                            false to null
                        }
                    }
                    if (outcome.first) {
                        if (outcome.second != null) {
                            sendEvent(
                                replyTo,
                                EngineProtocol.EVENT_ERROR,
                                "libADLMIDI interrumpió la reproducción: " + outcome.second
                            )
                        } else {
                            sendEvent(replyTo, EngineProtocol.EVENT_COMPLETED)
                        }
                        break
                    }
                }
                delay(180)
            }
        }
    }

    private fun copyDescriptor(descriptor: ParcelFileDescriptor, target: File) {
        ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
            FileOutputStream(target).use { output ->
                input.copyTo(output, 64 * 1024)
                output.fd.sync()
            }
        }
    }

    private fun releaseCurrentLocked() {
        val player = activePlayer
        activePlayer = null
        if (player != null) runCatching { player.close() }
        activeMidiFile?.delete()
        activeMidiFile = null
        playbackPaused = false
    }

    private fun sendProgress(target: Messenger?, detail: String) {
        sendEvent(target, EngineProtocol.EVENT_PROGRESS, detail)
    }

    private fun sendEvent(target: Messenger?, event: Int, detail: String? = null) {
        if (target == null) {
            Log.e(TAG, "No se puede responder: replyTo es null (evento=" + event + ").")
            return
        }
        runCatching {
            val reply = Message.obtain(null, event)
            if (detail != null) {
                reply.data = Bundle().apply {
                    putString(EngineProtocol.KEY_MESSAGE, detail)
                }
            }
            target.send(reply)
        }.onFailure { error ->
            Log.e(TAG, "No se pudo enviar el evento " + event + " a LumpForge.", error)
        }
    }

    override fun onDestroy() {
        completionMonitor?.cancel()
        completionMonitor = null
        scope.cancel()
        runCatching {
            activePlayer?.close()
            activePlayer = null
            activeMidiFile?.delete()
            activeMidiFile = null
            playbackPaused = false
        }
        super.onDestroy()
    }
}
