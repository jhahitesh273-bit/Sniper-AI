package com.hitesh.sniperai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SniperBrain {

    private val handler = Handler(Looper.getMainLooper())
    private val chatHistory = mutableListOf<Pair<String, String>>()

    fun processCommand(
        context: Context,
        rawInput: String,
        onLog: (String) -> Unit,
        onSpeak: (String) -> Unit
    ) {
        val cmd = rawInput.trim()
        val lower = cmd.lowercase(Locale.getDefault())

        // 0. INSTANT LOCAL GREETINGS (NO API NEEDED)
        if (lower == "hello" || lower == "hi" || lower == "hey" || lower == "hello sniper" ||
            lower == "hi sniper" || lower == "hey sniper" || lower == "sniper") {
            reply("Yes Boss, bataiye kya kaam hai?", onLog, onSpeak)
            return
        }

        // 1. LOCAL SYSTEM NAVIGATION (NO API NEEDED)
        when {
            lower == "go home" || lower.contains("home screen") || lower.contains("home jao") -> {
                SniperAccessibilityService.instance?.goHome()
                reply("Home screen par aa gaye, Boss.", onLog, onSpeak)
                return
            }
            lower == "go back" || lower.contains("peeche jao") || lower.contains("back karo") -> {
                SniperAccessibilityService.instance?.goBack()
                reply("Back kar diya, Boss.", onLog, onSpeak)
                return
            }
            lower.contains("open recent") || lower.contains("recent apps") -> {
                SniperAccessibilityService.instance?.openRecents()
                reply("Recent apps khol raha hoon.", onLog, onSpeak)
                return
            }
            lower.contains("open notification") || lower.contains("notification panel") -> {
                SniperAccessibilityService.instance?.openNotifications()
                reply("Notifications open kar di hain.", onLog, onSpeak)
                return
            }
            lower.contains("quick setting") || lower.contains("control center") -> {
                SniperAccessibilityService.instance?.openQuickSettings()
                reply("Quick settings khol di hain.", onLog, onSpeak)
                return
            }
            lower.contains("scroll down") || lower.contains("neeche scroll") -> {
                SniperAccessibilityService.instance?.scrollDown()
                reply("Neeche scroll kar diya.", onLog, onSpeak)
                return
            }
            lower.contains("scroll up") || lower.contains("upar scroll") -> {
                SniperAccessibilityService.instance?.scrollUp()
                reply("Upar scroll kar diya.", onLog, onSpeak)
                return
            }
            lower.contains("open wi-fi") || lower.contains("open wifi") || lower.contains("wifi settings") -> {
                openSystemSetting(context, Settings.ACTION_WIFI_SETTINGS)
                reply("Wi-Fi settings khol di hain.", onLog, onSpeak)
                return
            }
            lower.contains("open bluetooth") || lower.contains("bluetooth settings") -> {
                openSystemSetting(context, Settings.ACTION_BLUETOOTH_SETTINGS)
                reply("Bluetooth settings khol di hain.", onLog, onSpeak)
                return
            }
        }

        // 2. LOCAL CAMERA PHOTO
        if (lower.contains("take a photo") || lower.contains("take photo") || lower.contains("click a photo") ||
            lower.contains("selfie lo") || lower.contains("photo khicho") || lower.contains("open camera")) {
            SniperAccessibilityService.pendingPhotoCapture = true
            val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(camIntent)
                reply("Camera khol kar photo click kar raha hoon, Boss.", onLog, onSpeak)
            } catch (e: Exception) {
                reply("Camera open nahi ho paya.", onLog, onSpeak)
            }
            return
        }

        // 3. LOCAL PHONE CALL
        if (lower.startsWith("call ") || lower.contains("ko call") || lower.contains("phone lagao") ||
            lower.contains("call lagao") || lower.startsWith("dial ")) {
            val target = extractCallTarget(cmd)
            if (target.isNotEmpty()) {
                makePhoneCall(context, target, onLog, onSpeak)
                return
            }
        }

        // 4. LOCAL WHATSAPP MESSAGE
        if (lower.contains("whatsapp") && (lower.contains("send") || lower.contains("bhejo") || lower.contains("message") || lower.contains("karo"))) {
            handleWhatsAppCommand(context, cmd, onLog, onSpeak)
            return
        }

        // 5. LOCAL PHONEPE PAYMENT
        if ((lower.contains("phonepe") || lower.contains("phone pe")) &&
            (lower.contains("pay") || lower.contains("send") || lower.contains("bhejo") || lower.contains("payment") || lower.contains("transfer"))) {
            handlePhonePeCommand(context, cmd, onLog, onSpeak)
            return
        }

        // 6. LOCAL OPEN ANY APP
        if (lower.startsWith("open ") || lower.endsWith(" kholo") || lower.endsWith(" open karo")) {
            val appName = lower
                .removePrefix("open ")
                .removeSuffix(" kholo")
                .removeSuffix(" open karo")
                .trim()
            if (launchAppByName(context, appName)) {
                reply("$appName khol diya hai, Boss.", onLog, onSpeak)
                return
            }
        }

        // 7. REAL-TIME GOOGLE SEARCH + CONVERSATIONAL AI COMPANION
        askGeminiRealTime(context, cmd, onLog, onSpeak)
    }

    private fun extractCallTarget(cmd: String): String {
        return cmd
            .replace(Regex("(?i)\\b(please|can you|hey|sniper|make a|place a|give a|call|phone|lagao|laga do|karo|dial|to|ko)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun makePhoneCall(context: Context, target: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        val digitsOnly = target.replace(Regex("[^0-9+]"), "")
        val number = if (digitsOnly.length >= 7) digitsOnly else findContactNumber(context, target)

        if (number.isNullOrEmpty()) {
            reply("Boss, '$target' naam ka contact nahi mila. Ek baar naam check karke phir boliye.", onLog, onSpeak)
            return
        }

        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (hasPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:$number")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        reply("$target ko call laga raha hoon, Boss.", onLog, onSpeak)
    }

    private fun handleWhatsAppCommand(context: Context, cmd: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        val regexTo = Regex("(?i)(?:whatsapp|send|message)\\s+(?:to\\s+)?([a-zA-Z0-9\\s]+?)\\s+(?:saying|that|message|:|-|ki)\\s+(.+)")
        val match = regexTo.find(cmd)

        val contactName: String
        val messageText: String

        if (match != null) {
            contactName = match.groupValues[1].trim()
            messageText = match.groupValues[2].trim()
        } else {
            val parts = cmd.replace(Regex("(?i)(send|whatsapp|message|on|to|ko|bhejo|karo)"), "").trim().split(" ", limit = 2)
            contactName = parts.getOrElse(0) { "" }.trim()
            messageText = parts.getOrElse(1) { "Hello" }.trim()
        }

        val rawNum = findContactNumber(context, contactName)
        if (rawNum.isNullOrEmpty()) {
            reply("WhatsApp ke liye '$contactName' ka number nahi mila, Boss.", onLog, onSpeak)
            return
        }

        var cleanNum = rawNum.replace(Regex("[^0-9]"), "")
        if (cleanNum.length == 10) cleanNum = "91$cleanNum"

        SniperAccessibilityService.pendingWhatsAppSend = true
        val url = "https://api.whatsapp.com/send?phone=$cleanNum&text=${URLEncoder.encode(messageText, "UTF-8")}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage("com.whatsapp")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
            reply("$contactName ko WhatsApp par message bhej raha hoon.", onLog, onSpeak)
        } catch (e: Exception) {
            reply("WhatsApp open nahi ho paya, Boss.", onLog, onSpeak)
        }
    }

    private fun handlePhonePeCommand(context: Context, cmd: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        val amountMatch = Regex("\\b(\\d+)\\b").find(cmd)
        val amount = amountMatch?.groupValues?.get(1) ?: ""
        val namePart = cmd
            .replace(Regex("(?i)\\b(phonepe|phone pe|pay|send|payment|transfer|rupees|rs|inr|rupaye|bhejo|to|on|via|pe|ko|\\d+)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        SniperAccessibilityService.pendingPhonePeName = namePart
        SniperAccessibilityService.pendingPhonePeAmount = amount

        val launch = context.packageManager.getLaunchIntentForPackage("com.phonepe.app")
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            reply("PhonePe khol raha hoon $namePart ${if (amount.isNotEmpty()) "₹$amount" else ""} ke liye. PIN aane par enter kar dena Boss.", onLog, onSpeak)
        } else {
            reply("PhonePe install nahi hai, Boss.", onLog, onSpeak)
        }
    }

    private fun launchAppByName(context: Context, name: String): Boolean {
        val map = mapOf(
            "whatsapp" to "com.whatsapp",
            "phonepe" to "com.phonepe.app",
            "phone pe" to "com.phonepe.app",
            "tradingview" to "com.tradingview.tradingviewapp",
            "trading view" to "com.tradingview.tradingviewapp",
            "mt4" to "net.metaquotes.metatrader4",
            "metatrader 4" to "net.metaquotes.metatrader4",
            "mt5" to "net.metaquotes.metatrader5",
            "metatrader 5" to "net.metaquotes.metatrader5",
            "telegram" to "org.telegram.messenger",
            "youtube" to "com.google.android.youtube",
            "chrome" to "com.android.chrome",
            "gallery" to "com.vivo.gallery",
            "settings" to "com.android.settings"
        )
        val pkg = map[name.lowercase(Locale.getDefault())] ?: return false
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    private fun findContactNumber(context: Context, name: String): String? {
        if (name.isEmpty()) return null
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val cName = cursor.getString(0) ?: ""
                val cNum = cursor.getString(1) ?: ""
                if (cName.contains(name, ignoreCase = true)) {
                    return cNum
                }
            }
        }
        return null
    }

    private fun openSystemSetting(context: Context, action: String) {
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
    }

    private fun fetchActiveModelsForKey(apiKey: String): List<String> {
        val defaults = listOf(
            "gemini-flash-latest",
            "gemini-3-flash-preview",
            "gemini-3.1-flash-lite-preview",
            "gemini-2.5-flash"
        )
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models?key=$apiKey")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode == 200) {
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val arr = json.getJSONArray("models")
                val found = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val methods = item.optJSONArray("supportedGenerationMethods")?.toString() ?: ""
                    val name = item.getString("name").removePrefix("models/")
                    if (methods.contains("generateContent") && name.contains("flash")) {
                        found.add(name)
                    }
                }
                if (found.isNotEmpty()) (found + defaults).distinct() else defaults
            } else {
                defaults
            }
        } catch (_: Exception) {
            defaults
        }
    }

    private fun askGeminiRealTime(
        context: Context,
        prompt: String,
        onLog: (String) -> Unit,
        onSpeak: (String) -> Unit
    ) {
        val prefs = context.getSharedPreferences("sniper_ai_prefs", Context.MODE_PRIVATE)
        val rawKeys = prefs.getString("gemini_api_key", "")?.trim() ?: ""
        val apiKeys = rawKeys.split(",").map { it.trim() }.filter { it.isNotEmpty() }

        if (apiKeys.isEmpty()) {
            reply("Boss, pehle API key paste karke LOCK KEY dabaiye.", onLog, onSpeak)
            return
        }

        val currentDateTime = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())

        Thread {
            var finalAnswer: String? = null
            val errorLog = mutableListOf<String>()

            val contentsArray = JSONArray()
            val sysPrompt = "You are Sniper AI, a warm, witty, loyal personal AI companion and elite SMC/ICT forex trading analyst for Hitesh (call him 'Boss' naturally). Current Date & Time: $currentDateTime IST. CRITICAL RULE: Whenever asked about XAU/USD, Gold, BTC/USD, Forex pairs, USOIL, Nikkei 225, or USD economic news, ALWAYS use Google Search FIRST to fetch the exact live spot price, today's high/low, and breaking news—NEVER guess outdated historical prices. Base all Order Blocks, FVG, Liquidity Sweep, and Support/Resistance levels strictly around the live searched spot price. Keep replies crisp (3-4 natural Hinglish sentences) so voice playback sounds sharp and human."

            contentsArray.put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", sysPrompt)))
            })
            contentsArray.put(JSONObject().apply {
                put("role", "model")
                put("parts", JSONArray().put(JSONObject().put("text", "Samajh gaya Boss! Main live Google Search se real-time spot price check karke hi exact SMC/ICT levels dunga.")))
            })

            synchronized(chatHistory) {
                for ((role, msg) in chatHistory.takeLast(8)) {
                    contentsArray.put(JSONObject().apply {
                        put("role", role)
                        put("parts", JSONArray().put(JSONObject().put("text", msg)))
                    })
                }
            }

            contentsArray.put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            })

            // Try with Live Google Search Grounding first, then without tools if a model rejects tools
            val useSearchOptions = listOf(true, false)

            outerLoop@ for (apiKey in apiKeys) {
                val activeModels = fetchActiveModelsForKey(apiKey)
                for (useSearch in useSearchOptions) {
                    for (model in activeModels) {
                        try {
                            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
                            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                                requestMethod = "POST"
                                setRequestProperty("Content-Type", "application/json")
                                connectTimeout = 18000
                                readTimeout = 25000
                                doOutput = true
                            }

                            val body = JSONObject().apply {
                                put("contents", contentsArray)
                                if (useSearch) {
                                    put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                                }
                            }

                            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

                            val code = conn.responseCode
                            if (code == 200) {
                                val respText = conn.inputStream.bufferedReader().readText()
                                val json = JSONObject(respText)
                                val parts = json.getJSONArray("candidates")
                                    .getJSONObject(0)
                                    .getJSONObject("content")
                                    .getJSONArray("parts")
                                val sb = StringBuilder()
                                for (p in 0 until parts.length()) {
                                    val partObj = parts.getJSONObject(p)
                                    if (partObj.has("text")) {
                                        sb.append(partObj.getString("text")).append(" ")
                                    }
                                }
                                val clean = sb.toString().replace("*", "").trim()
                                if (clean.isNotEmpty()) {
                                    finalAnswer = clean
                                    break@outerLoop
                                }
                            } else {
                                val errBody = conn.errorStream?.bufferedReader()?.readText() ?: ""
                                val shortMsg = try {
                                    JSONObject(errBody).getJSONObject("error").getString("message").take(60)
                                } catch (e: Exception) {
                                    "HTTP $code"
                                }
                                errorLog.add("$model($code): $shortMsg")
                            }
                        } catch (e: Exception) {
                            errorLog.add("$model(NET): ${e.message?.take(40)}")
                        }
                    }
                }
            }

            handler.post {
                if (!finalAnswer.isNullOrEmpty()) {
                    synchron
