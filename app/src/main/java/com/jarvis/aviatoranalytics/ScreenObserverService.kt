package com.jarvis.aviatoranalytics

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

/**
 * Observa a interface e registra rótulos de controles encontrados.
 * Por segurança, nunca clica, aposta, altera valores ou aciona retirada.
 */
class ScreenObserverService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val root = rootInActiveWindow ?: return
        val labels = linkedSetOf<String>()
        collectLabels(root, labels, 0)
        root.recycle()

        val normalized = labels.map { it.lowercase(Locale.ROOT) }
        val bet = normalized.any { it.contains("apostar") || it == "bet" || it.contains("place bet") }
        val cashout = normalized.any {
            it.contains("retirar") || it.contains("resgatar") ||
                it.contains("cash out") || it.contains("cashout")
        }
        val page = event.packageName?.toString().orEmpty()
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString("observer_package", page)
            .putString("observer_labels", labels.take(30).joinToString(" • "))
            .putBoolean("observer_bet_found", bet)
            .putBoolean("observer_cashout_found", cashout)
            .putLong("observer_updated", System.currentTimeMillis())
            .apply()
    }

    private fun collectLabels(node: AccessibilityNodeInfo, out: MutableSet<String>, depth: Int) {
        if (depth > 18 || out.size >= 60) return
        node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { out.add(it.take(80)) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { out.add(it.take(80)) }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectLabels(child, out, depth + 1)
            child.recycle()
            if (out.size >= 60) break
        }
    }

    override fun onInterrupt() = Unit

    companion object {
        const val PREFS = "jarvis_autopilot"
    }
}