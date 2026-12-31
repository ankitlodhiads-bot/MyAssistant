package com.myassistant.app.core

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/** Only performs system buttons by voice. It does not read the screen. */
class AssistantAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    companion object {
        var instance: AssistantAccessibilityService? = null
    }
}
