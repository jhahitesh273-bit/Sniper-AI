package com.hitesh.sniperai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import java.util.Locale

class SniperWakeService : Service(), TextToSpeech.OnInitListener {

    companion object {
        var isRunning = false
        var onLogCallback: ((String) -> Unit)? = null
    }

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private val handler = Handler(Looper.getMainLooper())
    private var awaitFollowUpCommand = false

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        startForeground(101, buildNotification("Sniper AI Active — Say 'Hey Sniper'"))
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
            val prefs = getSharedPreferences("sniper_ai_prefs", MODE_PRIVATE)
            val isMale = prefs.getBoolean("boss_male_voice", true)
            tts?.setPitch(if (isMale) 0.78f else 1.22f)
            tts?.setSpeechRate(if (isMale) 1.02f else 1.06f)
        }
    }

    private fun speak(text: String) {
        val prefs = getSharedPreferences("sniper_ai_prefs", MODE_PRIVATE)
        val isMale = prefs.getBoolean("boss_male_voice", true)
        tts?.setPitch(if (isMale) 0.78f else 1.22f)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "SNIPER_BG")
    }

    private fun initRecognizer() {
        speechRecognizer?.destroy()
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onError(error: Int) {
                    handler.postDelayed({ startListeningLoop() }, 600)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val heard = matches?.firstOrNull()?.trim() ?: ""
                    if (heard.isNotEmpty()) {
                        handleHeardPhrase(heard)
                    }
                    handler.postDelayed({ startListeningLoop() }, 500)
                }
            })
        }
    }

    private fun handleHeardPhrase(phrase: String) {
        val lower = phrase.lowercase(Locale.getDefault())
        val hasWakeWord = lower.contains("sniper") || lower.contains("snipe")

        if (hasWakeWord) {
            val afterWake = phrase
                .replace(Regex("(?i).*?hey[\\s,]+sniper[,.!\\s]*"), "")
                .replace(Regex("(?i).*?sniper[,.!\\s]*"), "")
                .trim()

            onLogCallback?.invoke("\n[VOICE] $phrase")
            if (afterWake.isEmpty()) {
                awaitFollowUpCommand = true
                speak("Yes Boss?")
                onLogCallback?.invoke("[SNIPER] Yes Boss? Listening...")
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
        }
    }

    private fun startListeningLoop() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            handler.postDelayed({ initRecognizer(); startListeningLoop() }, 1500)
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
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
    }
}
