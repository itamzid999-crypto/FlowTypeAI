package com.flowtype.ai.service

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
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
        // Track the last editable field the user focused, clicked or typed in,
        // so ✓ can insert there even if focus reporting is flaky (Messenger etc).
        if (source.isEditable &&
            (source.isFocused || event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
                event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED)
        ) {
            lastEditableNodeRef = WeakReference(source)
        } else {
            findFocusedEditable(source)?.let { lastEditableNodeRef = WeakReference(it) }
        }
    }

    private fun findFocusedEditable(node: AccessibilityNodeInfo?, depth: Int = 0): AccessibilityNodeInfo? {
        if (node == null || depth > 40) return null
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            findFocusedEditable(node.getChild(i), depth + 1)?.let { return it }
        }
        return null
    }

    private fun collectEditables(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, depth: Int = 0) {
        if (node == null || depth > 40 || out.size > 8) return
        if (node.isEditable && node.isVisibleToUser) out.add(node)
        for (i in 0 until node.childCount) collectEditables(node.getChild(i), out, depth + 1)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        _isConnected.value = false
        instance = null
        lastEditableNodeRef = null
        super.onDestroy()
    }

    private fun resolveTargetNode(): AccessibilityNodeInfo? {
        // 1) Focused editable in ANY window (keyboard/app windows included),
        //    not just rootInActiveWindow — this was missing Messenger fields.
        try {
            for (window in windows.orEmpty()) {
                if (window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
                val root = window.root ?: continue
                if (root.packageName == packageName) continue
                val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                if (focused != null && focused.isEditable) return focused
                findFocusedEditable(root)?.let { return it }
            }
        } catch (_: Exception) {
            // Fall through to cached/active checks.
        }
        // 2) Last editable the user touched/focused.
        val cached = lastEditableNodeRef?.get()
        if (cached != null && cached.isEditable && cached.refresh() && cached.isVisibleToUser) {
            return cached
        }
        // 3) Active window focused input.
        val activeRoot = rootInActiveWindow
        val focused = activeRoot?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) return focused
        // 4) Exactly one visible editable on screen: unambiguous, use it.
        if (activeRoot != null && activeRoot.packageName != packageName) {
            val editables = mutableListOf<AccessibilityNodeInfo>()
            collectEditables(activeRoot, editables)
            if (editables.size == 1) return editables[0]
        }
        return null
    }

    fun insertText(text: String): InsertResult {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return InsertResult.Error("বসানোর মতো লেখা নেই।")
        }

        val node = resolveTargetNode()
        if (node == null) {
            copyToClipboard(this, cleanText)
            return InsertResult.FallbackCopied(
                "কোনো লেখার জায়গায় কার্সর পাওয়া যায়নি, লেখা কপি করা হয়েছে — পেস্ট করে নিন।"
            )
        }

        val existing = node.text?.toString().orEmpty()
        val isShowingHint = node.isShowingHintText
        val effectiveExisting = if (isShowingHint) "" else existing

        if (!node.isFocused) node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val rawStart = node.textSelectionStart
        val selectionStart = if (rawStart < 0) effectiveExisting.length
            else rawStart.coerceIn(0, effectiveExisting.length)
        val rawEnd = node.textSelectionEnd
        val selectionEnd = if (rawEnd < selectionStart) selectionStart
            else rawEnd.coerceIn(selectionStart, effectiveExisting.length)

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
                    "সরাসরি লেখা বসাতে Accessibility-তে FlowType AI চালু করুন। লেখা কপি করা হয়েছে।"
                )
            }
            return service.insertText(text)
        }

        /** Height of the on-screen keyboard window, 0 when hidden/unknown. */
        fun imeHeightPx(): Int {
            val service = instance?.get() ?: return 0
            return try {
                val ime = service.windows.orEmpty()
                    .firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                    ?: return 0
                val bounds = Rect()
                ime.getBoundsInScreen(bounds)
                bounds.height().coerceAtLeast(0)
            } catch (_: Exception) {
                0
            }
        }

        fun copyToClipboard(context: Context, text: String) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return
            clipboard.setPrimaryClip(ClipData.newPlainText("FlowType AI", text))
        }
    }
}
