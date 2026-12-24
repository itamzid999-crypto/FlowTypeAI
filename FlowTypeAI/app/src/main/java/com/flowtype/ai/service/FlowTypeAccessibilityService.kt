package com.flowtype.ai.service

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

sealed class InsertResult {
    data class Success(val method: String) : InsertResult()
    data class FallbackCopied(val reason: String) : InsertResult()
    data class Error(val message: String) : InsertResult()
}

/**
 * Inserts dictated text into the currently focused editable field using
 * ACTION_SET_TEXT when supported, with a Clipboard + ACTION_PASTE fallback.
 * Never submits forms or messages automatically.
 */
class FlowTypeAccessibilityService : AccessibilityService() {

    private var lastEditableNodeRef: WeakReference<AccessibilityNodeInfo>? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = WeakReference(this)
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.packageName == packageName) return
        val source = event.source ?: return
        if (source.isEditable && source.isFocused) {
            lastEditableNodeRef = WeakReference(source)
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        _isConnected.value = false
        instance = null
        lastEditableNodeRef = null
        super.onDestroy()
    }

    private fun resolveTargetNode(): AccessibilityNodeInfo? {
        val activeRoot = rootInActiveWindow
        val focused = activeRoot?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) {
            return focused
        }
        val cached = lastEditableNodeRef?.get()
        if (cached != null && cached.isEditable && cached.refresh()) {
            return cached
        }
        return null
    }

    fun insertText(text: String): InsertResult {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return InsertResult.Error("There is no text to insert yet.")
        }

        val node = resolveTargetNode()
        if (node == null) {
            copyToClipboard(this, cleanText)
            return InsertResult.FallbackCopied(
                "No focused text field detected. Text was copied to your clipboard so you can paste it manually."
            )
        }

        val existing = node.text?.toString().orEmpty()
        val isShowingHint = node.isShowingHintText
        val effectiveExisting = if (isShowingHint) "" else existing

        val selectionStart = node.textSelectionStart.coerceIn(0, effectiveExisting.length)
        val selectionEnd = node.textSelectionEnd.coerceIn(selectionStart, effectiveExisting.length)

        val needsLeadingSpace = selectionStart > 0 &&
            effectiveExisting.isNotEmpty() &&
            !effectiveExisting[selectionStart - 1].isWhitespace()

        val insertion = if (needsLeadingSpace) " $cleanText" else cleanText
        val merged = buildString {
            append(effectiveExisting.substring(0, selectionStart))
            append(insertion)
            append(effectiveExisting.substring(selectionEnd))
        }

        val setArgs = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, merged)
        }

        val setSucceeded = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)
        if (setSucceeded) {
            val newCursor = (selectionStart + insertion.length).coerceIn(0, merged.length)
            val cursorArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, newCursor)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, newCursor)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, cursorArgs)
            return InsertResult.Success("ACTION_SET_TEXT")
        }

        // Clipboard paste fallback for editors that reject ACTION_SET_TEXT.
        copyToClipboard(this, insertion)
        val pasted = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        return if (pasted) {
            InsertResult.Success("ACTION_PASTE")
        } else {
            InsertResult.FallbackCopied(
                "This field blocked automatic insertion. Text was copied to your clipboard."
            )
        }
    }

    companion object {
        private var instance: WeakReference<FlowTypeAccessibilityService>? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun insertIntoFocusedField(context: Context, text: String): InsertResult {
            val service = instance?.get()
            if (service == null) {
                copyToClipboard(context, text)
                return InsertResult.FallbackCopied(
                    "Enable FlowType AI Accessibility Service in Settings for direct insertion. Text copied to clipboard."
                )
            }
            return service.insertText(text)
        }

        fun copyToClipboard(context: Context, text: String) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return
            clipboard.setPrimaryClip(ClipData.newPlainText("FlowType AI", text))
        }
    }
}
