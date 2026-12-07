package com.hitesh.sniperai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import java.util.Locale

class SniperWakeService : Service(), TextToSpeech.OnInitListener {

    companion object {
        var isRunning = false
        var isSpeaking = false
        var onLogCallback: ((String) -> Unit)? = null
        var useMaleVoice = true
    }

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private val handler = Handler(Looper.getMainLooper())
    private var awaitFollowUpCommand = false
    private lateinit var audioManager: AudioManager

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        createNotificationChannel()
        startForeground(101, buildNotification("Sniper AI Active (Media-Safe Mode)"))
        tts = TextToSpeech(this, this)
        initRecognizer()
        startListeningLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("en", "IN")
            tts?.setPitch(if (useMaleVoice) 0.85f else 1.1f)
            tts?.setSpeechRate(1.02f)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    isSpeaking = true
                    handler.post {
                        try { speechRecognizer?.cancel() } catch (_: Exception) {}
                    }
                }
                override fun onDone(utteranceId: String?) {
                    isSpeaking = false
                    handler.postDelayed({ startListeningLoop() }, 600)
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    isSpeaking = false
                    handler.postDelayed({ startListeningLoop() }, 600)
                }
            })
        }
    }

    fun speak(text: String) {
        isSpeaking = true
        try { speechRecognizer?.cancel() } catch (_: Exception) {}
        tts?.setPitch(if (useMaleVoice) 0.85f else 1.1f)
        val params = Bundle()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "SNIPER_UTTERANCE")
    }

    private fun initRecognizer() {
        try { speechRecognizer?.destroy() } catch (_: Exception) {}
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    val delay = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 2000L else 1200L
                    handler.postDelayed({ startListeningLoop() }, delay)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val phrase = matches?.firstOrNull()?.trim() ?: ""
                    if (phrase.isNotEmpty() && !isSpeaking) {
                        handleHeardPhrase(phrase)
                    } else {
                        handler.postDelayed({ startListeningLoop() }, 800)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    private fun handleHeardPhrase(phrase: String) {
        val lower = phrase.lowercase(Locale.getDefault())
        val hasWakeWord = lower.contains("sniper") || lower.contains("snipe")

        if (hasWakeWord) {
            val afterWake = phrase
                .replace(Regex("(?i).*?hey[\\s,]+sniper[,.!?\\s]*"), "")
                .replace(Regex("(?i).*?hello[\\s,]+sniper[,.!?\\s]*"), "")
                .replace(Regex("(?i).*?hi[\\s,]+sniper[,.!?\\s]*"), "")
                .replace(Regex("(?i).*?sniper[,.!?\\s]*"), "")
                .trim()

            onLogCallback?.invoke("\n[VOICE] $phrase")
            if (afterWake.isEmpty()) {
                awaitFollowUpCommand = true
                speak("Yes Boss, bataiye?")
                onLogCallback?.invoke("[SNIPER] Yes Boss, bataiye?")
            } else {
                awaitFollowUpCommand = false
                SniperBrain.processCommand(
                    this,
                    afterWake,
                    onLog = { log -> onLogCallback?.invoke(log) },
                    onSpeak = { msg -> speak(msg) }
                )
            }
        } else if (awaitFollowUpCommand) {
            awaitFollowUpCommand = false
            onLogCallback?.invoke("\n[BOSS] $phrase")
            SniperBrain.processCommand(
                this,
                phrase,
                onLog = { log -> onLogCallback?.invoke(log) },
                onSpeak = { msg -> speak(msg) }
            )
        } else {
            handler.postDelayed({ startListeningLoop() }, 800)
        }
    }

    private fun startListeningLoop() {
        // PAUSE MIC WHEN REELS/MUSIC/VIDEOS ARE PLAYING OR WHEN SNIPER IS SPEAKING
        if (isSpeaking || audioManager.isMusicActive) {
            handler.postDelayed({ startListeningLoop() }, 1500)
            return
        }
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            handler.postDelayed({
                initRecognizer()
                startListeningLoop()
            }, 1500)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "sniper_wake_channel",
                "Sniper AI Wake Listener",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, "sniper_wake_channel")
            .setContentTitle("SNIPER AI // ONLINE")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        try { speechRecognizer?.destroy() } catch (_: Exception) {}
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
    }
}
