package com.hitesh.sniperai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tvStatusBadge: TextView
    private lateinit var tvVoiceMode: TextView
    private lateinit var tvConsoleLog: TextView
    private lateinit var svConsole: ScrollView
    private lateinit var etApiKey: EditText
    private lateinit var etCommandInput: EditText

    private var tts: TextToSpeech? = null
    private var isBossMaleVoice = true

    private val prefs by lazy {
        getSharedPreferences("sniper_ai_prefs", Context.MODE_PRIVATE)
    }

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spokenText = matches?.firstOrNull()?.trim() ?: ""
            if (spokenText.isNotEmpty()) {
                etCommandInput.setText(spokenText)
                executeCommand(spokenText)
            }
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        startWakeServiceIfPermitted()
        updateStatusBadge()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatusBadge = findViewById(R.id.tvStatusBadge)
        tvVoiceMode = findViewById(R.id.tvVoiceMode)
        tvConsoleLog = findViewById(R.id.tvConsoleLog)
        svConsole = findViewById(R.id.svConsole)
        etApiKey = findViewById(R.id.etApiKey)
        etCommandInput = findViewById(R.id.etCommandInput)

        val btnEnableAccess: Button = findViewById(R.id.btnEnableAccess)
        val btnSwitchVoice: Button = findViewById(R.id.btnSwitchVoice)
        val btnSaveKey: Button = findViewById(R.id.btnSaveKey)
        val btnGoldBrief: Button = findViewById(R.id.btnGoldBrief)
        val btnBtcBrief: Button = findViewById(R.id.btnBtcBrief)
        val btnMarketNews: Button = findViewById(R.id.btnMarketNews)
        val btnSendCommand: Button = findViewById(R.id.btnSendCommand)
        val btnMicTrigger: Button = findViewById(R.id.btnMicTrigger)

        tts = TextToSpeech(this, this)

        val savedKey = prefs.getString("gemini_api_key", "") ?: ""
        if (savedKey.isNotEmpty()) {
            etApiKey.setText(savedKey)
        }

        isBossMaleVoice = prefs.getBoolean("boss_male_voice", true)
        updateVoiceLabel()

        SniperWakeService.onLogCallback = { msg ->
            runOnUiThread { appendLog(msg) }
        }

        requestAllRequiredPermissions()
        requestIgnoreBatteryOptimization()

        btnEnableAccess.setOnClickListener {
            speakBoss("Ok Boss, opening Accessibility settings.")
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnSwitchVoice.setOnClickListener {
            isBossMaleVoice = !isBossMaleVoice
            prefs.edit().putBoolean("boss_male_voice", isBossMaleVoice).apply()
            applyVoiceProfile()
            updateVoiceLabel()
            speakBoss("Ok Boss, voice profile switched.")
            appendLog("[SYSTEM] Voice switched to ${if (isBossMaleVoice) "Deep Boss Male" else "Tactical Female"}")
        }

        btnSaveKey.setOnClickListener {
            val key = etApiKey.text.toString().trim()
            if (key.isEmpty()) {
                Toast.makeText(this, "Enter Gemini API Key first", Toast.LENGTH_SHORT).show()
            } else {
                prefs.edit().putString("gemini_api_key", key).apply()
                speakBoss("Ok Boss, API key locked in vault.")
                appendLog("[SYSTEM] Gemini API Key saved securely.")
            }
        }

        btnGoldBrief.setOnClickListener {
            executeCommand("Give XAU/USD SMC daily bias, liquidity sweeps, supply/demand zones, and key support resistance levels.")
        }

        btnBtcBrief.setOnClickListener {
            executeCommand("Give BTC/USD market structure bias, BOS/ChoCH levels, and key liquidity targets.")
        }

        btnMarketNews.setOnClickListener {
            executeCommand("Check high-impact USD Forex news events, session context in IST, and Gold impact.")
        }

        btnSendCommand.setOnClickListener {
            val cmd = etCommandInput.text.toString().trim()
            if (cmd.isNotEmpty()) {
                etCommandInput.setText("")
                executeCommand(cmd)
            }
        }

        btnMicTrigger.setOnClickListener {
            startManualVoiceListening()
        }

        if (intent?.action == Intent.ACTION_ASSIST) {
            startManualVoiceListening()
        }
    }

    private fun executeCommand(rawInput: String) {
        appendLog("\n[BOSS] $rawInput")
        SniperBrain.processCommand(
            this,
            rawInput,
            onLog = { log -> runOnUiThread { appendLog(log) } },
            onSpeak = { speech -> runOnUiThread { speakBoss(speech) } }
        )
    }

    private fun startWakeServiceIfPermitted() {
        val micGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted && !SniperWakeService.isRunning) {
            val serviceIntent = Intent(this, SniperWakeService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            appendLog("[SYSTEM] Hands-Free 'Hey Sniper' Wake Engine ONLINE.")
        }
    }

    private fun requestIgnoreBatteryOptimization() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            }
        } catch (_: Exception) {}
    }

    private fun requestAllRequiredPermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.CAMERA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            startWakeServiceIfPermitted()
        }
    }

    private fun startManualVoiceListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak command, Boss...")
        }
        try {
            speechLauncher.launch(intent)
        } catch (e: Exception) {
            appendLog("[ERROR] Voice recognizer unavailable.")
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatusBadge()
        startWakeServiceIfPermitted()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("en", "IN")
            applyVoiceProfile()
        }
    }

    private fun applyVoiceProfile() {
        if (isBossMaleVoice) {
            tts?.setPitch(0.78f)
            tts?.setSpeechRate(1.02f)
        } else {
            tts?.setPitch(1.22f)
            tts?.setSpeechRate(1.06f)
        }
    }

    private fun updateVoiceLabel() {
        tvVoiceMode.text = if (isBossMaleVoice) "VOICE: DEEP BOSS (MALE)" else "VOICE: TACTICAL AI (FEMALE)"
    }

    private fun updateStatusBadge() {
        val accActive = SniperAccessibilityService.instance != null
        val wakeActive = SniperWakeService.isRunning
        if (accActive && wakeActive) {
            tvStatusBadge.text = "● OS + WAKE ENGINE: ACTIVE"
            tvStatusBadge.setTextColor(0xFF00FFA3.toInt())
        } else if (accActive) {
            tvStatusBadge.text = "● OS CONTROL: ACTIVE"
            tvStatusBadge.setTextColor(0xFF00FFA3.toInt())
        } else {
            tvStatusBadge.text = "● TAP OS CONTROL TO ENABLE"
            tvStatusBadge.setTextColor(0xFFFFD700.toInt())
        }
    }

    private fun speakBoss(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "SNIPER_UTTERANCE")
    }

    private fun appendLog(line: String) {
        tvConsoleLog.append("\n$line")
        svConsole.post { svConsole.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
