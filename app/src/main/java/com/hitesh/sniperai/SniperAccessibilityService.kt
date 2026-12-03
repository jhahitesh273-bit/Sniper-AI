package com.hitesh.sniperai

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class SniperAccessibilityService : AccessibilityService() {

    companion object {
        var instance: SniperAccessibilityService? = null
        var pendingWhatsAppSend = false
        var pendingPhotoCapture = false
        var pendingPhonePeName = ""
        var pendingPhonePeAmount = ""
    }

    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return

        if (pendingWhatsAppSend && pkg == "com.whatsapp") {
            handler.postDelayed({
                if (clickByText("Send") || clickByDesc("Send")) {
                    pendingWhatsAppSend = false
                }
            }, 900)
        }

        if (pendingPhotoCapture && (pkg.contains("camera") || pkg.contains("vivo"))) {
            handler.postDelayed({
                if (clickByDesc("Shutter") || clickByDesc("Take photo") || clickByText("Capture") || clickByDesc("Photo")) {
                    pendingPhotoCapture = false
                } else {
                    tapCenterBottomShutter()
                    pendingPhotoCapture = false
                }
            }, 1300)
        }

        if (pendingPhonePeName.isNotEmpty() && pkg == "com.phonepe.app") {
            val targetName = pendingPhonePeName
            val targetAmt = pendingPhonePeAmount
            pendingPhonePeName = ""
            pendingPhonePeAmount = ""

            handler.postDelayed({
                clickByText("To Mobile Number") || clickByText("To Contact") || clickByText("Search")
                handler.postDelayed({
                    inputTextInFocused(targetName)
                    handler.postDelayed({
                        clickByText(targetName)
                        if (targetAmt.isNotEmpty()) {
                            handler.postDelayed({
                                inputTextInFocused(targetAmt)
                                handler.postDelayed({
                                    clickByText("Proceed to Pay") || clickByText("Pay")
                                }, 700)
                            }, 900)
                        }
                    }, 1000)
                }, 700)
            }, 1200)
        }
    }

    override fun onInterrupt() {
        instance = null
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun openRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun openNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun openQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    fun clickByText(targetText: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val nodes = root.findAccessibilityNodeInfosByText(targetText)
        for (node in nodes) {
            if (clickNodeOrParent(node)) return true
        }
        return false
    }

    fun clickByDesc(desc: String): Boolean {
        val root = rootInActiveWindow ?: return false
        return findAndClickByDesc(root, desc)
    }

    private fun findAndClickByDesc(node: AccessibilityNodeInfo?, target: String): Boolean {
        if (node == null) return false
        val contentDesc = node.contentDescription?.toString() ?: ""
        if (contentDesc.contains(target, ignoreCase = true)) {
            if (clickNodeOrParent(node)) return true
        }
        for (i in 0 until node.childCount) {
            if (findAndClickByDesc(node.getChild(i), target)) return true
        }
        return false
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo?): Boolean {
        var current = node
        while (current != null) {
            if (current.isClickable) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
        }
        return false
    }

    fun inputTextInFocused(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditableNode(root) ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val found = findEditableNode(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    private fun tapCenterBottomShutter() {
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val y = metrics.heightPixels * 0.85f
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 80))
            .build()
        dispatchGesture(gesture, null, null)
    }

    fun scrollDown(): Boolean = performSwipe(0.5f, 0.78f, 0.5f, 0.25f)
    fun scrollUp(): Boolean = performSwipe(0.5f, 0.25f, 0.5f, 0.78f)

    private fun performSwipe(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        val metrics = resources.displayMetrics
        val path = Path().apply {
            moveTo(metrics.widthPixels * x1, metrics.heightPixels * y1)
            lineTo(metrics.widthPixels * x2, metrics.heightPixels * y2)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300))
            .build()
        return dispatchGesture(gesture, null, null)
    }
}
