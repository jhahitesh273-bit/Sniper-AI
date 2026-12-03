package com.hitesh.sniperai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.Locale

object SniperBrain {

    private var isTorchOn = false

    fun processCommand(
        context: Context,
        rawInput: String,
        onLog: (String) -> Unit,
        onSpeak: (String) -> Unit
    ) {
        val cleaned = rawInput
            .replace(Regex("(?i)^hey[\\s,]+sniper[,.!\\s]*"), "")
            .replace(Regex("(?i)^sniper[,.!\\s]*"), "")
            .trim()

        if (cleaned.isEmpty()) {
            onSpeak("Yes Boss? Command me.")
            onLog("[SNIPER] Yes Boss? Listening...")
            return
        }

        val lower = cleaned.lowercase(Locale.getDefault())
        val acc = SniperAccessibilityService.instance

        // 1. TORCH / FLASHLIGHT CONTROL
        if (lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light")) {
            val turnOn = !lower.contains("off") && !lower.contains("band") && !lower.contains("close")
            toggleTorch(context, turnOn, onLog, onSpeak)
            return
        }

        // 2. WI-FI / INTERNET / BLUETOOTH SETTINGS PANEL
        if (lower.contains("wifi") || lower.contains("wi-fi") || lower.contains("internet") || lower.contains("data")) {
            onSpeak("Ok Boss, opening internet controls.")
            onLog("[SNIPER] Opening Connectivity Panel.")
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return
        }

        if (lower.contains("bluetooth")) {
            onSpeak("Ok Boss, opening Bluetooth settings.")
            val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return
        }

        // 3. NAVIGATION & GESTURES
        if (lower == "home" || lower == "go home" || lower.contains("home screen")) {
            onSpeak("Ok Boss.")
            acc?.goHome()
            onLog("[SNIPER] Executed Home.")
            return
        }
        if (lower == "back" || lower == "go back" || lower == "piche jao") {
            onSpeak("Ok Boss.")
            acc?.goBack()
            onLog("[SNIPER] Executed Back.")
            return
        }
        if (lower.contains("recent")) {
            onSpeak("Ok Boss, opening recents.")
            acc?.openRecents()
            return
        }
        if (lower.contains("notification")) {
            onSpeak("Ok Boss.")
            acc?.openNotifications()
            return
        }
        if (lower.contains("quick setting") || lower.contains("control center")) {
            onSpeak("Ok Boss.")
            acc?.openQuickSettings()
            return
        }
        if (lower.contains("scroll down") || lower.contains("neeche scroll")) {
            onSpeak("Ok Boss.")
            acc?.scrollDown()
            return
        }
        if (lower.contains("scroll up") || lower.contains("upar scroll")) {
            onSpeak("Ok Boss.")
            acc?.scrollUp()
            return
        }

        // 4. TAP / CLICK ON SCREEN ELEMENT
        if (lower.startsWith("click ") || lower.startsWith("tap ")) {
            val target = cleaned.substringAfter(" ").trim()
            onSpeak("Ok Boss, tapping $target.")
            val ok = acc?.clickByText(target) ?: false
            onLog(if (ok) "[SNIPER] Clicked '$target'." else "[WARN] '$target' not found on screen.")
            return
        }

        // 5. PHOTO CAPTURE (AUTO SHUTTER CLICK)
        if (lower.contains("click photo") || lower.contains("take photo") || lower.contains("selfie") || lower.contains("photo khicho") || lower.contains("photo click")) {
            onSpeak("Ok Boss, capturing photo now.")
            onLog("[SNIPER] Launching camera & auto-capturing...")
            SniperAccessibilityService.pendingPhotoCapture = true
            val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(camIntent)
            return
        }

        // 6. PHONEPE PAYMENT AUTOMATION
        if (lower.contains("phonepe") || lower.contains("phone pe") || lower.contains("pay ")) {
            handlePhonePeCommand(context, cleaned, onLog, onSpeak)
            return
        }

        // 7. WHATSAPP MESSAGE AUTOMATION
        if (lower.contains("whatsapp")) {
            handleWhatsAppCommand(context, cleaned, onLog, onSpeak)
            return
        }

        // 8. CALL BY CONTACT NAME OR NUMBER
        if (lower.startsWith("call ") || lower.contains("ko call") || lower.contains("call karo")) {
            handleCallCommand(context, cleaned, onLog, onSpeak)
            return
        }

        // 9. OPEN ANY APP (INCLUDING VIVO ALBUMS / GALLERY)
        if (lower.startsWith("open ") || lower.endsWith(" kholo") || lower.startsWith("launch ")) {
            val appQuery = lower
                .removePrefix("open ")
                .removePrefix("launch ")
                .removeSuffix(" kholo")
                .trim()
            openTargetApp(context, appQuery, onLog, onSpeak)
            return
        }

        // 10. FOREX SMC & AI INTELLIGENCE (ZERO-429 ENGINE)
        onSpeak("Ok Boss, scanning now.")
        querySniperIntelligence(context, cleaned, onLog, onSpeak)
    }

    private fun toggleTorch(context: Context, turnOn: Boolean, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        try {
            val camManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = camManager.cameraIdList.firstOrNull { id ->
                camManager.getCameraCharacteristics(id)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId != null) {
                camManager.setTorchMode(cameraId, turnOn)
                isTorchOn = turnOn
                val state = if (turnOn) "ON" else "OFF"
                onSpeak("Ok Boss, torch turned $state.")
                onLog("[SNIPER] Torch is now $state.")
            }
        } catch (e: Exception) {
            onLog("[ERROR] Torch failed: ${e.message}")
        }
    }

    private fun handleCallCommand(context: Context, cleaned: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        val target = cleaned
            .replace(Regex("(?i)^call\\s+"), "")
            .replace(Regex("(?i)\\s*ko\\s+call.*"), "")
            .replace(Regex("(?i)\\s*call\\s+karo.*"), "")
            .trim()

        val digitsOnly = target.replace(" ", "")
        val number = if (digitsOnly.length >= 7 && digitsOnly.all { it.isDigit() || it == '+' }) {
            digitsOnly
        } else {
            findContactNumber(context, target)
        }

        if (number != null) {
            onSpeak("Ok Boss, calling $target.")
            onLog("[SNIPER] Dialing $target ($number)...")
            val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                context.startActivity(callIntent)
            } else {
                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(dialIntent)
            }
        } else {
            onSpeak("Boss, contact $target not found.")
            onLog("[WARN] Contact '$target' not found.")
        }
    }

    private fun handleWhatsAppCommand(context: Context, cleaned: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        // Patterns: "Rishab ko whatsapp par message karo ki main aa raha hu" OR "whatsapp Rishab hello"
        val regexHindi = Regex("(?i)(.+?)\\s+ko\\s+whatsapp.*?(?:ki|that|message)\\s+(.+)")
        val regexEng = Regex("(?i)whatsapp\\s+(?:to\\s+)?([a-zA-Z0-9_]+)\\s+(?:saying\\s+|that\\s+|message\\s+)?(.+)")

        var name = ""
        var msg = ""

        val m1 = regexHindi.find(cleaned)
        val m2 = regexEng.find(cleaned)
        if (m1 != null) {
            name = m1.groupValues[1].trim()
            msg = m1.groupValues[2].trim()
        } else if (m2 != null) {
            name = m2.groupValues[1].trim()
            msg = m2.groupValues[2].trim()
        } else {
            openTargetApp(context, "whatsapp", onLog, onSpeak)
            return
        }

        val rawNum = findContactNumber(context, name)
        if (rawNum == null) {
            onSpeak("Boss, $name ka number contacts mein nahi mila.")
            onLog("[WARN] WhatsApp contact '$name' not found.")
            return
        }

        var cleanNum = rawNum.replace(Regex("[^0-9]"), "")
        if (cleanNum.length == 10) cleanNum = "91$cleanNum"

        onSpeak("Ok Boss, sending WhatsApp message to $name.")
        onLog("[SNIPER] WhatsApp -> $name: $msg")
        SniperAccessibilityService.pendingWhatsAppSend = true

        val url = "https://api.whatsapp.com/send?phone=$cleanNum&text=${URLEncoder.encode(msg, "UTF-8")}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage("com.whatsapp")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun handlePhonePeCommand(context: Context, cleaned: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        val amtMatch = Regex("(\\d+)").find(cleaned)
        val amount = amtMatch?.groupValues?.get(1) ?: ""

        val nameMatch = Regex("(?i)(?:se\\s+|to\\s+)?([a-zA-Z]+)\\s+(?:ko\\s+)?\\d+").find(cleaned)
        val name = nameMatch?.groupValues?.get(1)?.trim() ?: ""

        if (name.isNotEmpty() && amount.isNotEmpty()) {
            SniperAccessibilityService.pendingPhonePeName = name
            SniperAccessibilityService.pendingPhonePeAmount = amount
            onSpeak("Ok Boss, opening PhonePe to pay $amount rupees to $name. Enter UPI PIN to confirm.")
            onLog("[SNIPER] PhonePe Flow -> $name | ₹$amount")
        } else {
            onSpeak("Ok Boss, opening PhonePe.")
        }
        openTargetApp(context, "phonepe", onLog, onSpeak)
    }

    private fun findContactNumber(context: Context, nameQuery: String): String? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null, null, null
        )
        var bestMatch: String? = null
        cursor?.use {
            val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (it.moveToNext()) {
                val cName = it.getString(nameIdx) ?: ""
                val cNum = it.getString(numIdx) ?: ""
                if (cName.equals(nameQuery, ignoreCase = true)) return cNum
                if (cName.contains(nameQuery, ignoreCase = true)) bestMatch = cNum
            }
        }
        return bestMatch
    }

    private fun openTargetApp(context: Context, rawApp: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        val pm = context.packageManager
        val normalized = when {
            rawApp.contains("gallery") || rawApp.contains("album") || rawApp.contains("photo") -> "albums"
            rawApp.contains("camera") -> "camera"
            rawApp.contains("mt4") || rawApp.contains("metatrader 4") -> "metatrader 4"
            rawApp.contains("mt5") || rawApp.contains("metatrader 5") -> "metatrader 5"
            else -> rawApp
        }

        val knownPackages = mapOf(
            "albums" to "com.vivo.gallery",
            "phonepe" to "com.phonepe.app",
            "whatsapp" to "com.whatsapp",
            "tradingview" to "com.tradingview.tradingviewapp",
            "metatrader 4" to "net.metaquotes.metatrader4",
            "metatrader 5" to "net.metaquotes.metatrader5",
            "telegram" to "org.telegram.messenger",
            "youtube" to "com.google.android.youtube",
            "chrome" to "com.android.chrome",
            "instagram" to "com.instagram.android",
            "settings" to "com.android.settings"
        )

        val directPkg = knownPackages[normalized]
        if (directPkg != null) {
            val intent = pm.getLaunchIntentForPackage(directPkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                onSpeak("Ok Boss, opening $normalized.")
                onLog("[SNIPER] Launched $normalized.")
                context.startActivity(intent)
                return
            }
        }

        // Dynamic search across ALL installed apps on Vivo T4x
        val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(launcherIntent, 0)
        for (info in apps) {
            val label = info.loadLabel(pm).toString().lowercase(Locale.getDefault())
            if (label == normalized || label.contains(normalized) || normalized.contains(label)) {
                val launch = pm.getLaunchIntentForPackage(info.activityInfo.packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    onSpeak("Ok Boss, opening $label.")
                    onLog("[SNIPER] Launched $label.")
                    context.startActivity(launch)
                    return
                }
            }
        }

        onSpeak("Boss, $rawApp app nahi mila.")
        onLog("[WARN] App '$rawApp' not found.")
    }

    private fun querySniperIntelligence(
        context: Context,
        prompt: String,
        onLog: (String) -> Unit,
        onSpeak: (String) -> Unit
    ) {
        val prefs = context.getSharedPreferences("sniper_ai_prefs", Context.MODE_PRIVATE)
        val apiKey = prefs.getString("gemini_api_key", "")?.trim() ?: ""
        if (apiKey.isEmpty()) {
            onLog("[WARN] Boss, paste Gemini API Key in Sniper AI app first.")
            onSpeak("Boss, please set your Gemini API key first.")
            return
        }

        Thread {
            val modelsToTry = listOf("gemini-3.6-flash", "gemini-3.1-flash-lite", "gemini-3.8-flash")
            var success = false
            var lastError = ""

            for (modelName in modelsToTry) {
                try {
                    val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent")
                    val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("x-goog-api-key", apiKey)
                        connectTimeout = 20000
                        readTimeout = 25000
                        doOutput = true
                    }

                    val systemPrompt = """
                        You are Sniper AI, an elite personal OS & Forex SMC trading assistant built exclusively for Hitesh (Boss).
                        Rules:
                        1. Always begin with "Ok Boss," in a sharp, loyal tactical tone.
                        2. Forex/Crypto Expertise: For XAU/USD, BTC/USD, XRP/USD, USOIL, and USD news, apply Smart Money Concepts (BOS, ChoCH, EQH/EQL, liquidity sweeps, supply/demand zones, Fibonacci levels), IST (UTC+5:30) London/NY session context, and exact lot size / pip / risk-reward math when asked.
                        3. Keep responses concise, structured, and crisp.
                    """.trimIndent()

                    val payload = JSONObject().apply {
                        put("systemInstruction", JSONObject().apply {
                            put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                        })
                        put("contents", JSONArray().put(JSONObject().apply {
                            put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                        }))
                    }

                    OutputStreamWriter(conn.outputStream, "UTF-8").use { writer ->
                        writer.write(payload.toString())
                        writer.flush()
                    }

                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val responseText = BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }

                    if (code in 200..299) {
                        val reply = JSONObject(responseText)
                            .getJSONArray("candidates").getJSONObject(0)
                            .getJSONObject("content").getJSONArray("parts")
                            .getJSONObject(0).getString("text").trim()

                        onLog("[SNIPER] $reply")
                        val shortSpeech = reply.lines().firstOrNull()?.take(130) ?: "Ok Boss, analysis ready."
                        onSpeak(shortSpeech)
                        success = true
                        break
                    } else {
                        lastError = "[$modelName | $code] $responseText"
                    }
                } catch (e: Exception) {
                    lastError = "[$modelName] ${e.message}"
                }
            }

            if (!success) {
                onLog("[API ERROR] $lastError")
                onSpeak("Boss, API quota limit reached. Check console.")
            }
        }.start()
    }
}
