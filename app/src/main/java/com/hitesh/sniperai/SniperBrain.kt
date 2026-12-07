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

    fun processCommand(context: Context, rawInput: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        val cmd = rawInput.trim()
        val lower = cmd.lowercase(Locale.getDefault())

        if (lower in listOf("hello", "hi", "hey", "hello sniper", "hi sniper", "hey sniper", "sniper")) {
            reply("Yes Boss, bataiye kya kaam hai?", onLog, onSpeak)
            return
        }

        when {
            lower == "go home" || lower.contains("home screen") || lower.contains("home jao") -> {
                SniperAccessibilityService.instance?.goHome()
                reply("Home screen par aa gaye, Boss.", onLog, onSpeak); return
            }
            lower == "go back" || lower.contains("peeche jao") || lower.contains("back karo") -> {
                SniperAccessibilityService.instance?.goBack()
                reply("Back kar diya, Boss.", onLog, onSpeak); return
            }
            lower.contains("open recent") || lower.contains("recent apps") -> {
                SniperAccessibilityService.instance?.openRecents()
                reply("Recent apps khol raha hoon.", onLog, onSpeak); return
            }
            lower.contains("open notification") || lower.contains("notification panel") -> {
                SniperAccessibilityService.instance?.openNotifications()
                reply("Notifications open kar di hain.", onLog, onSpeak); return
            }
            lower.contains("quick setting") || lower.contains("control center") -> {
                SniperAccessibilityService.instance?.openQuickSettings()
                reply("Quick settings khol di hain.", onLog, onSpeak); return
            }
            lower.contains("scroll down") || lower.contains("neeche scroll") -> {
                SniperAccessibilityService.instance?.scrollDown()
                reply("Neeche scroll kar diya.", onLog, onSpeak); return
            }
            lower.contains("scroll up") || lower.contains("upar scroll") -> {
                SniperAccessibilityService.instance?.scrollUp()
                reply("Upar scroll kar diya.", onLog, onSpeak); return
            }
            lower.contains("open wi-fi") || lower.contains("open wifi") || lower.contains("wifi settings") -> {
                openSystemSetting(context, Settings.ACTION_WIFI_SETTINGS)
                reply("Wi-Fi settings khol di hain.", onLog, onSpeak); return
            }
            lower.contains("open bluetooth") || lower.contains("bluetooth settings") -> {
                openSystemSetting(context, Settings.ACTION_BLUETOOTH_SETTINGS)
                reply("Bluetooth settings khol di hain.", onLog, onSpeak); return
            }
        }

        if (lower.contains("take a photo") || lower.contains("take photo") || lower.contains("click a photo") ||
            lower.contains("selfie lo") || lower.contains("photo khicho") || lower.contains("open camera")) {
            SniperAccessibilityService.pendingPhotoCapture = true
            try {
                context.startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                reply("Camera khol kar photo click kar raha hoon, Boss.", onLog, onSpeak)
            } catch (e: Exception) { reply("Camera open nahi ho paya.", onLog, onSpeak) }
            return
        }

        if (lower.startsWith("call ") || lower.contains("ko call") || lower.contains("phone lagao") || lower.contains("call lagao") || lower.startsWith("dial ")) {
            val target = cmd.replace(Regex("(?i)\\b(please|can you|hey|sniper|make a|place a|give a|call|phone|lagao|laga do|karo|dial|to|ko)\\b"), " ").replace(Regex("\\s+"), " ").trim()
            if (target.isNotEmpty()) { makePhoneCall(context, target, onLog, onSpeak); return }
        }

        if (lower.contains("whatsapp") && (lower.contains("send") || lower.contains("bhejo") || lower.contains("message") || lower.contains("karo"))) {
            handleWhatsAppCommand(context, cmd, onLog, onSpeak); return
        }

        if ((lower.contains("phonepe") || lower.contains("phone pe")) && (lower.contains("pay") || lower.contains("send") || lower.contains("bhejo") || lower.contains("payment") || lower.contains("transfer"))) {
            handlePhonePeCommand(context, cmd, onLog, onSpeak); return
        }

        if (lower.startsWith("open ") || lower.endsWith(" kholo") || lower.endsWith(" open karo")) {
            val appName = lower.removePrefix("open ").removeSuffix(" kholo").removeSuffix(" open karo").trim()
            if (launchAppByName(context, appName)) { reply("$appName khol diya hai, Boss.", onLog, onSpeak); return }
        }

        askGeminiRealTime(context, cmd, onLog, onSpeak)
    }

    private fun makePhoneCall(context: Context, target: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        val digits = target.replace(Regex("[^0-9+]"), "")
        val number = if (digits.length >= 7) digits else findContactNumber(context, target)
        if (number.isNullOrEmpty()) { reply("Boss, '$target' naam ka contact nahi mila.", onLog, onSpeak); return }
        val action = if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) Intent.ACTION_CALL else Intent.ACTION_DIAL
        context.startActivity(Intent(action, Uri.parse("tel:$number")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        reply("$target ko call laga raha hoon, Boss.", onLog, onSpeak)
    }

    private fun handleWhatsAppCommand(context: Context, cmd: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        val match = Regex("(?i)(?:whatsapp|send|message)\\s+(?:to\\s+)?([a-zA-Z0-9\\s]+?)\\s+(?:saying|that|message|:|-|ki)\\s+(.+)").find(cmd)
        val contactName: String
        val messageText: String
        if (match != null) {
            contactName = match.groupValues[1].trim(); messageText = match.groupValues[2].trim()
        } else {
            val parts = cmd.replace(Regex("(?i)(send|whatsapp|message|on|to|ko|bhejo|karo)"), "").trim().split(" ", limit = 2)
            contactName = parts.getOrElse(0) { "" }.trim(); messageText = parts.getOrElse(1) { "Hello" }.trim()
        }
        val rawNum = findContactNumber(context, contactName)
        if (rawNum.isNullOrEmpty()) { reply("WhatsApp ke liye '$contactName' ka number nahi mila, Boss.", onLog, onSpeak); return }
        var cleanNum = rawNum.replace(Regex("[^0-9]"), "")
        if (cleanNum.length == 10) cleanNum = "91$cleanNum"
        SniperAccessibilityService.pendingWhatsAppSend = true
        val url = "https://api.whatsapp.com/send?phone=$cleanNum&text=${URLEncoder.encode(messageText, "UTF-8")}"
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { setPackage("com.whatsapp"); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            reply("$contactName ko WhatsApp par message bhej raha hoon.", onLog, onSpeak)
        } catch (e: Exception) { reply("WhatsApp open nahi ho paya, Boss.", onLog, onSpeak) }
    }

    private fun handlePhonePeCommand(context: Context, cmd: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        val amount = Regex("\\b(\\d+)\\b").find(cmd)?.groupValues?.get(1) ?: ""
        val namePart = cmd.replace(Regex("(?i)\\b(phonepe|phone pe|pay|send|payment|transfer|rupees|rs|inr|rupaye|bhejo|to|on|via|pe|ko|\\d+)\\b"), " ").replace(Regex("\\s+"), " ").trim()
        SniperAccessibilityService.pendingPhonePeName = namePart
        SniperAccessibilityService.pendingPhonePeAmount = amount
        val launch = context.packageManager.getLaunchIntentForPackage("com.phonepe.app")
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(launch)
            reply("PhonePe khol raha hoon $namePart ${if (amount.isNotEmpty()) "₹$amount" else ""} ke liye.", onLog, onSpeak)
        } else { reply("PhonePe install nahi hai, Boss.", onLog, onSpeak) }
    }

    private fun launchAppByName(context: Context, name: String): Boolean {
        val map = mapOf(
            "whatsapp" to "com.whatsapp", "phonepe" to "com.phonepe.app", "phone pe" to "com.phonepe.app",
            "tradingview" to "com.tradingview.tradingviewapp", "trading view" to "com.tradingview.tradingviewapp",
            "mt4" to "net.metaquotes.metatrader4", "mt5" to "net.metaquotes.metatrader5",
            "telegram" to "org.telegram.messenger", "youtube" to "com.google.android.youtube",
            "chrome" to "com.android.chrome", "gallery" to "com.vivo.gallery", "settings" to "com.android.settings"
        )
        val pkg = map[name.lowercase(Locale.getDefault())] ?: return false
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(intent)
        return true
    }

    private fun findContactNumber(context: Context, name: String): String? {
        if (name.isEmpty() || ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if ((c.getString(0) ?: "").contains(name, ignoreCase = true)) return c.getString(1)
            }
        }
        return null
    }

    private fun openSystemSetting(context: Context, action: String) {
        context.startActivity(Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }

    private fun fetchActiveModels(apiKey: String): List<String> {
        val defaults = listOf("gemini-flash-latest", "gemini-3-flash-preview", "gemini-3.1-flash-lite-preview", "gemini-2.5-flash")
        return try {
            val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models?key=$apiKey").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; connectTimeout = 8000; readTimeout = 8000
            }
            if (conn.responseCode == 200) {
                val arr = JSONObject(conn.inputStream.bufferedReader().readText()).getJSONArray("models")
                val found = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val name = item.getString("name").removePrefix("models/")
                    if ((item.optJSONArray("supportedGenerationMethods")?.toString() ?: "").contains("generateContent") && name.contains("flash")) found.add(name)
                }
                if (found.isNotEmpty()) (found + defaults).distinct() else defaults
            } else defaults
        } catch (_: Exception) { defaults }
    }

    private fun askGeminiRealTime(context: Context, prompt: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        val apiKeys = (context.getSharedPreferences("sniper_ai_prefs", Context.MODE_PRIVATE).getString("gemini_api_key", "") ?: "")
            .split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (apiKeys.isEmpty()) { reply("Boss, pehle API key paste karke LOCK KEY dabaiye.", onLog, onSpeak); return }

        val now = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        Thread {
            var finalAnswer: String? = null
            val errorLog = mutableListOf<String>()
            val contents = JSONArray()
            val sys = "You are Sniper AI, loyal AI companion and elite SMC/ICT forex analyst for Hitesh (call him Boss). Date: $now IST. CRITICAL: For XAU/USD, Gold, BTC/USD, Forex, USOIL, Nikkei 225, or USD news, ALWAYS use Google Search FIRST to get the exact live spot price and intraday high/low—NEVER guess old prices. Give crisp 3-4 sentence Hinglish replies."

            contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", sys))))
            contents.put(JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", "Samajh gaya Boss! Live Google Search se exact spot price check karke hi SMC levels dunga."))))
            synchronized(chatHistory) {
                for ((r, m) in chatHistory.takeLast(8)) contents.put(JSONObject().put("role", r).put("parts", JSONArray().put(JSONObject().put("text", m))))
            }
            contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt))))

            outer@ for (key in apiKeys) {
                val models = fetchActiveModels(key)
                for (useSearch in listOf(true, false)) {
                    for (model in models) {
                        try {
                            val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key").openConnection() as HttpURLConnection).apply {
                                requestMethod = "POST"; setRequestProperty("Content-Type", "application/json")
                                connectTimeout = 18000; readTimeout = 25000; doOutput = true
                            }
                            val body = JSONObject().put("contents", contents)
                            if (useSearch) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

                            if (conn.responseCode == 200) {
                                val parts = JSONObject(conn.inputStream.bufferedReader().readText()).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                                val sb = StringBuilder()
                                for (p in 0 until parts.length()) if (parts.getJSONObject(p).has("text")) sb.append(parts.getJSONObject(p).getString("text")).append(" ")
                                val clean = sb.toString().replace("*", "").trim()
                                if (clean.isNotEmpty()) { finalAnswer = clean; break@outer }
                            } else {
                                errorLog.add("$model(${conn.responseCode})")
                            }
                        } catch (e: Exception) { errorLog.add("$model(ERR)") }
                    }
                }
            }

            handler.post {
                if (!finalAnswer.isNullOrEmpty()) {
                    synchronized(chatHistory) {
                        chatHistory.add("user" to prompt); chatHistory.add("model" to finalAnswer!!)
                        if (chatHistory.size > 16) { chatHistory.removeAt(0); chatHistory.removeAt(0) }
                    }
                    reply(finalAnswer!!, onLog, onSpeak)
                } else {
                    reply("Boss, API issue aaya: ${errorLog.firstOrNull() ?: "Unknown"}", onLog, onSpeak)
                }
            }
        }.start()
    }

    private fun reply(text: String, onLog: (String) -> Unit, onSpeak: (String) -> Unit) {
        onLog("\n[SNIPER] $text")
        onSpeak(text)
    }
}
