package com.hitesh.sniperai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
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
            val spokenText = matches?.firstOrNull()?.trim()
            if (!spokenText.isNullOrEmpty()) {
                etCommandInput.setText(spokenText)
                handleBossCommand(spokenText)
            }
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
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

        requestCorePermissions()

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
            handleBossCommand("Sniper, give me live XAU/USD Gold price, intraday trend, and key support resistance levels.")
        }

        btnBtcBrief.setOnClickListener {
            handleBossCommand("Sniper, give me live BTC/USD price, market structure bias, and key levels.")
        }

        btnMarketNews.setOnClickListener {
            handleBossCommand("Sniper, check today's high-impact USD Forex news events and market sentiment.")
        }

        btnSendCommand.setOnClickListener {
            val cmd = etCommandInput.text.toString().trim()
            if (cmd.isNotEmpty()) {
                etCommandInput.setText("")
                handleBossCommand(cmd)
            }
        }

        btnMicTrigger.setOnClickListener {
            startVoiceListening()
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatusBadge()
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
        tvVoiceMode.text = if (isBossMaleVoice) {
            "VOICE: DEEP BOSS (MALE)"
        } else {
            "VOICE: TACTICAL AI (FEMALE)"
        }
    }

    private fun updateStatusBadge() {
        val active = SniperAccessibilityService.instance != null
        if (active) {
            tvStatusBadge.text = "● OS CONTROL: ACTIVE & LOCKED"
            tvStatusBadge.setTextColor(0xFF00FFA3.toInt())
        } else {
            tvStatusBadge.text = "● OS CONTROL: TAP BUTTON TO ENABLE"
            tvStatusBadge.setTextColor(0xFFFFD700.toInt())
        }
    }

    private fun requestCorePermissions() {
        val perms = arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.CAMERA
        )
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun startVoiceListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak command, Boss...")
        }
        try {
            speechLauncher.launch(intent)
        } catch (e: Exception) {
            appendLog("[ERROR] Voice recognizer unavailable on device.")
        }
    }

    private fun handleBossCommand(rawInput: String) {
        appendLog("\n[BOSS] $rawInput")

        val cleaned = rawInput
            .replace(Regex("(?i)^hey\\s+sniper[,\\s]*"), "")
            .replace(Regex("(?i)^sniper[,\\s]*"), "")
            .trim()

        val lower = cleaned.lowercase(Locale.getDefault())
        val service = SniperAccessibilityService.instance

        // 1. Direct OS Navigation & Gesture Commands
        when {
            lower == "home" || lower == "go home" || lower.contains("home screen") -> {
                speakBoss("Ok Boss, going to home screen.")
                if (service?.goHome() == true) {
                    appendLog("[SNIPER] Ok Boss, executed Home.")
                } else {
                    appendLog("[WARN] Enable OS Control (Accessibility) first, Boss.")
                }
                return
            }

            lower == "back" || lower == "go back" -> {
                speakBoss("Ok Boss, going back.")
                if (service?.goBack() == true) {
                    appendLog("[SNIPER] Ok Boss, executed Back.")
                } else {
                    appendLog("[WARN] Enable OS Control (Accessibility) first, Boss.")
                }
                return
            }

            lower.contains("recent") -> {
                speakBoss("Ok Boss, opening recent apps.")
                service?.openRecents()
                appendLog("[SNIPER] Ok Boss, opened Recents.")
                return
            }

            lower.contains("notification") -> {
                speakBoss("Ok Boss, pulling down notifications.")
                service?.openNotifications()
                appendLog("[SNIPER] Ok Boss, opened Notifications.")
                return
            }

            lower.contains("scroll down") || lower.contains("neeche scroll") -> {
                speakBoss("Ok Boss, scrolling down.")
                service?.scrollDown()
                appendLog("[SNIPER] Ok Boss, scrolled down.")
                return
            }

            lower.contains("scroll up") || lower.contains("upar scroll") -> {
                speakBoss("Ok Boss, scrolling up.")
                service?.scrollUp()
                appendLog("[SNIPER] Ok Boss, scrolled up.")
                return
            }

            lower.startsWith("click ") || lower.startsWith("tap ") -> {
                val target = cleaned.substringAfter(" ").trim()
                speakBoss("Ok Boss, tapping $target.")
                val clicked = service?.clickByText(target) ?: false
                appendLog(if (clicked) "[SNIPER] Ok Boss, clicked '$target'." else "[WARN] '$target' not found on screen.")
                return
            }

            lower.contains("open camera") || lower.contains("camera kholo") -> {
                speakBoss("Ok Boss, opening camera.")
                appendLog("[SNIPER] Ok Boss, launching Camera.")
                try {
                    startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                } catch (e: Exception) {
                    appendLog("[ERROR] Could not open Camera.")
                }
                return
            }

            lower.startsWith("open ") || lower.endsWith(" kholo") -> {
                val appQuery = lower
                    .removePrefix("open ")
                    .removeSuffix(" kholo")
                    .trim()
                speakBoss("Ok Boss, opening $appQuery.")
                openTargetApp(appQuery)
                return
            }

            lower.startsWith("call ") -> {
                val number = cleaned.substringAfter(" ").replace(" ", "")
                if (number.any { it.isDigit() }) {
                    speakBoss("Ok Boss, calling $number.")
                    appendLog("[SNIPER] Ok Boss, dialing $number.")
                    val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number"))
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                        startActivity(callIntent)
                    } else {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
                    }
                    return
                }
            }
        }

        // 2. Live Forex & Intelligence Query via Gemini API
        speakBoss("Ok Boss, analyzing now.")
        queryGeminiTactical(cleaned)
    }

    private fun openTargetApp(appName: String) {
        val knownPackages = mapOf(
            "tradingview" to "com.tradingview.tradingviewapp",
            "mt4" to "net.metaquotes.metatrader4",
            "metatrader 4" to "net.metaquotes.metatrader4",
            "mt5" to "net.metaquotes.metatrader5",
            "metatrader 5" to "net.metaquotes.metatrader5",
            "telegram" to "org.telegram.messenger",
            "whatsapp" to "com.whatsapp",
            "youtube" to "com.google.android.youtube",
            "chrome" to "com.android.chrome",
            "instagram" to "com.instagram.android",
            "settings" to "com.android.settings"
        )

        val directPkg = knownPackages[appName]
        if (directPkg != null) {
            val launchIntent = packageManager.getLaunchIntentForPackage(directPkg)
            if (launchIntent != null) {
                appendLog("[SNIPER] Ok Boss, launched $appName.")
                startActivity(launchIntent)
                return
            }
        }

        val installedApps = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
        for (appInfo in installedApps) {
            val label = packageManager.getApplicationLabel(appInfo).toString().lowercase(Locale.getDefault())
            if (label.contains(appName)) {
                val intent = packageManager.getLaunchIntentForPackage(appInfo.packageName)
                if (intent != null) {
                    appendLog("[SNIPER] Ok Boss, launched $label.")
                    startActivity(intent)
                    return
                }
            }
        }
        appendLog("[WARN] Boss, app '$appName' not found on device.")
    }

    private fun queryGeminiTactical(prompt: String) {
        val apiKey = prefs.getString("gemini_api_key", "")?.trim() ?: ""
        if (apiKey.isEmpty()) {
            appendLog("[WARN] Boss, paste your Gemini API Key above and tap LOCK KEY first.")
            speakBoss("Boss, please lock your Gemini API key first.")
            return
        }

        appendLog("[SNIPER] Scanning live data...")

        Thread {
            try {
                val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent")
                val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                    connectTimeout = 20000
                    readTimeout = 25000
                    doOutput = true
                }

                val systemPrompt = """
                    You are Sniper AI, an elite tactical personal OS & Forex trading assistant built exclusively for your Boss (Hitesh).
                    Rules:
                    1. Always start your reply with "Ok Boss," and maintain a sharp, loyal, concise tactical tone.
                    2. For Forex/Crypto queries (like XAU/USD, BTC/USD, USD news), use Google Search grounding to provide current live prices, intraday bias, and exact support/resistance levels.
                    3. Keep responses crisp, structured, and easy to read on a mobile HUD console.
                """.trimIndent()

                val payload = JSONObject().apply {
                    put("systemInstruction", JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                    })
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                    }))
                    put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                }

                OutputStreamWriter(conn.outputStream, "UTF-8").use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val responseText = BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }

                if (code in 200..299) {
                    val json = JSONObject(responseText)
                    val reply = json.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")
                        .trim()

                    runOnUiThread {
                        appendLog("[SNIPER] $reply")
                        val shortSpeech = reply.lines().firstOrNull()?.take(180) ?: "Ok Boss, analysis ready on screen."
                        speakBoss(shortSpeech)
                    }
                } else {
                    runOnUiThread {
                        appendLog("[API ERROR $code] $responseText")
                        speakBoss("Boss, API returned an error. Check console.")
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    appendLog("[NETWORK ERROR] ${e.message}")
                    speakBoss("Boss, connection failed.")
                }
            }
        }.start()
    }

    private fun speakBoss(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "SNIPER_UTTERANCE")
    }

    private fun appendLog(line: String) {
        tvConsoleLog.append("\n$line")
        svConsole.post {
            svConsole.fullScroll(View.FOCUS_DOWN)
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
