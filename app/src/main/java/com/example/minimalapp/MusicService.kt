package com.example.minimalapp

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.util.Log

class MusicService : NotificationListenerService() {

    private var mediaSessionManager: MediaSessionManager? = null
    private var currentController: MediaController? = null

    // Callback para escuchar cambios en la app de música actual
    private var controllerCallback: MediaController.Callback? = null

    // Handler para reintentos y evitar bloqueos
    private val handler = Handler(Looper.getMainLooper())
    private var retryCount = 0

    // Receptor de comandos desde MainActivity
    private val commandReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val command = intent?.getStringExtra("command")

            if (command == "refresh_info") {
                // CORRECCIÓN VITAL: "Memoria Inmediata"
                // Si ya sabemos qué app estaba tocando, enviamos esa info YA MISMO.
                // Esto evita que la pantalla se borre al volver al inicio.
                if (currentController != null) {
                    broadcastMusicInfo(currentController)
                }

                // Aparte, iniciamos un escaneo fresco por si algo cambió en segundo plano
                retryCount = 0
                searchForMusicWithRetry()
                return
            }

            // Control de Botones (Universal para cualquier app)
            if (currentController != null) {
                try {
                    when (command) {
                        "next" -> currentController?.transportControls?.skipToNext()
                        "prev" -> currentController?.transportControls?.skipToPrevious()
                        "play_pause" -> {
                            val state = currentController?.playbackState?.state
                            if (state == PlaybackState.STATE_PLAYING) {
                                currentController?.transportControls?.pause()
                            } else {
                                currentController?.transportControls?.play()
                            }
                        }
                    }
                } catch (e: Exception) {
                    // Si la app murió, limpiamos
                    currentController = null
                    broadcastEmptyState()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Registro del receptor de comandos
        val filter = IntentFilter("com.example.minimalapp.ACTION_CMD")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(commandReceiver, filter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(commandReceiver, filter)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(commandReceiver)
        handler.removeCallbacksAndMessages(null)
        unregisterCallback()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        initMediaSessions()
        retryCount = 0
        searchForMusicWithRetry()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        mediaSessionManager = null
        unregisterCallback()
    }

    private fun initMediaSessions() {
        mediaSessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val component = ComponentName(this, MusicService::class.java)
        try {
            mediaSessionManager?.addOnActiveSessionsChangedListener({ controllers ->
                // Si se abre o cierra una app, escaneamos inmediatamente
                retryCount = 0
                searchForMusicWithRetry()
            }, component)
        } catch (e: SecurityException) { }
    }

    private fun searchForMusicWithRetry() {
        val component = ComponentName(this, MusicService::class.java)
        try {
            val activeSessions = mediaSessionManager?.getActiveSessions(component)
            val foundMusic = processControllers(activeSessions)

            // Si NO encontramos música sonando, reintentamos hasta 10 veces (5 segundos)
            // Esto es crucial para apps lentas como Spotify o Navegadores
            if (!foundMusic && retryCount < 10) {
                retryCount++
                handler.postDelayed({ searchForMusicWithRetry() }, 500)
            }
        } catch (e: SecurityException) { }
    }

    private fun processControllers(controllers: List<MediaController>?): Boolean {
        if (controllers.isNullOrEmpty()) {
            // PROTECCIÓN CONTRA PARPADEO:
            // Solo borramos la pantalla si ya intentamos 10 veces y confirmamos que no hay nada.
            // Si es el primer intento fallido, mantenemos la info anterior en pantalla.
            if (retryCount >= 10) {
                unregisterCallback()
                currentController = null
                broadcastEmptyState()
            }
            return false
        }

        // 1. Prioridad: Buscar CUALQUIER app que esté REPRODUCIENDO (Universal)
        val playingController = controllers.find {
            it.playbackState?.state == PlaybackState.STATE_PLAYING ||
                    it.playbackState?.state == PlaybackState.STATE_BUFFERING
        }

        // 2. Respaldo: Buscar CUALQUIER app que esté PAUSADA
        val pausedController = controllers.find {
            it.playbackState?.state == PlaybackState.STATE_PAUSED
        }

        // Elegimos: El que suena gana. Si no, el pausado.
        val selectedController = playingController ?: pausedController

        if (selectedController == null) {
            // Solo limpiamos si agotamos los reintentos
            if (retryCount >= 10) {
                unregisterCallback()
                currentController = null
                broadcastEmptyState()
            }
            return false
        }

        // Si cambiamos de app (ej: de Spotify a YouTube), actualizamos el "oido" (callback)
        if (currentController?.packageName != selectedController.packageName || currentController == null) {
            unregisterCallback()
            currentController = selectedController
            registerCallback(currentController)
        }

        // Enviamos la info a la pantalla
        broadcastMusicInfo(currentController)

        // Retornamos true si hay música SONANDO (para detener los reintentos)
        return playingController != null
    }

    private fun unregisterCallback() {
        if (currentController != null && controllerCallback != null) {
            try {
                currentController?.unregisterCallback(controllerCallback!!)
            } catch (e: Exception) {}
        }
        controllerCallback = null
    }

    private fun registerCallback(controller: MediaController?) {
        if (controller == null) return

        controllerCallback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                // Si la app se detiene totalmente (STOPPED), borramos la info
                if (state?.state == PlaybackState.STATE_STOPPED || state?.state == PlaybackState.STATE_NONE) {
                    broadcastEmptyState()
                } else {
                    broadcastMusicInfo(controller)
                }
            }
            override fun onMetadataChanged(metadata: MediaMetadata?) {
                broadcastMusicInfo(controller)
            }
            override fun onSessionDestroyed() {
                // Si matan la app desde recientes
                unregisterCallback()
                currentController = null
                broadcastEmptyState()

                // Buscamos si hay otra app de respaldo disponible
                retryCount = 0
                searchForMusicWithRetry()
            }
        }

        try {
            controller.registerCallback(controllerCallback!!)
        } catch (e: Exception) {
            currentController = null
        }
    }

    private fun broadcastMusicInfo(controller: MediaController?) {
        if (controller == null) {
            broadcastEmptyState()
            return
        }

        val state = controller.playbackState?.state
        val isPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""

        // Si no hay título, no enviamos nada (esperamos al siguiente intento)
        if (title.isEmpty()) return

        val intent = Intent("com.example.minimalapp.MUSIC_UPDATE")
        intent.setPackage(packageName)
        intent.putExtra("hasData", true) // Bandera: "Tengo datos válidos"
        intent.putExtra("isPlaying", isPlaying)
        intent.putExtra("title", title)
        intent.putExtra("artist", artist)
        sendBroadcast(intent)
    }

    private fun broadcastEmptyState() {
        val intent = Intent("com.example.minimalapp.MUSIC_UPDATE")
        intent.setPackage(packageName)
        intent.putExtra("hasData", false) // Bandera: "Limpia la pantalla"
        intent.putExtra("isPlaying", false)
        sendBroadcast(intent)
    }
}