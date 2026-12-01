package com.ratskey.v2.ui

import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import com.ratskey.v2.layout.PositionedKey

/**
 * Accessible virtual buttons for the existing canvas keyboard. This owner is deliberately
 * independent of touch recognition: only explicit accessibility click actions may invoke input.
 * Static key labels/bounds are the only information exposed; never supply editor/query contents.
 */
internal class KeyboardAccessibilityProvider(
    private val host: View,
    private val keys: () -> List<PositionedKey>,
    private val label: (PositionedKey) -> String,
    private val canActivate: () -> Boolean,
    private val click: (PositionedKey) -> Boolean,
    private val sensitive: () -> Boolean = { false },
    private val longClick: ((PositionedKey) -> Boolean)? = null,
    private val canLongClick: (PositionedKey) -> Boolean = { false },
) : AccessibilityNodeProvider() {

    private data class VirtualKey(val id: Int, val key: PositionedKey)

    private val manager = host.context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    private var previousKeys: List<PositionedKey>? = null
    private var nodes = emptyList<VirtualKey>()
    private var nextId = 1
    private var focused = INVALID
    private var hovered = INVALID

    val focusedKey: PositionedKey?
        get() {
            syncKeys()
            return nodes.find { it.id == focused }?.key
        }

    /** Call after rebuilding actual display geometry. Old node IDs cannot activate new keys. */
    fun layoutChanged() {
        syncKeys()
        labelsChanged()
    }

    /** Call after a shift/mode-label state change, without changing key identity. */
    fun labelsChanged() {
        if (manager.isEnabled && host.isAttachedToWindow) {
            val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
            event.contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
            host.sendAccessibilityEventUnchecked(event)
        }
    }

    /** Release virtual focus when the keyboard is hidden/detached. */
    fun clearVirtualFocus() {
        if (hovered != INVALID) sendVirtualEvent(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
        if (focused != INVALID)
            sendVirtualEvent(focused, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
        hovered = INVALID
        focused = INVALID
        host.invalidate()
    }

    private fun syncKeys() {
        val current = keys()
        if (current === previousKeys) return
        if (current == previousKeys) {
            previousKeys = current
            return
        }
        clearVirtualFocus()
        previousKeys = current
        nodes = current.map { VirtualKey(nextId++, it) }
    }

    override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? {
        syncKeys()
        if (virtualViewId == HOST) {
            val info = AccessibilityNodeInfo.obtain(host)
            // Preserve the existing host's description/class/state for instrumentation and a11y.
            host.onInitializeAccessibilityNodeInfo(info)
            nodes.forEach { info.addChild(host, it.id) }
            return info
        }
        val node = nodes.find { it.id == virtualViewId } ?: return null
        val info = AccessibilityNodeInfo.obtain()
        info.setSource(host, node.id)
        info.setParent(host)
        info.packageName = host.context.packageName
        info.className = "android.widget.Button"
        info.contentDescription = label(node.key).ifBlank { "Key" }
        info.isPassword = sensitive()
        info.isEnabled = host.isEnabled
        info.isClickable = host.isEnabled
        info.isFocusable = true
        info.isAccessibilityFocused = node.id == focused
        if (host.isEnabled) {
            info.addAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (longClick != null && canLongClick(node.key)) {
                info.isLongClickable = true
                info.addAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
            }
        }
        info.addAction(
            if (node.id == focused) AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS
            else AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,
        )
        val bounds = keyBounds(node.key)
        info.setBoundsInParent(bounds)
        val visible = Rect()
        val visibleToUser = host.isShown && host.windowVisibility == View.VISIBLE &&
            host.getLocalVisibleRect(visible) && Rect.intersects(bounds, visible)
        val screen = Rect(bounds)
        if (visibleToUser) screen.intersect(visible)
        val location = IntArray(2)
        host.getLocationOnScreen(location)
        screen.offset(location[0], location[1])
        info.setBoundsInScreen(screen)
        info.isVisibleToUser = visibleToUser
        return info
    }

    override fun findFocus(focus: Int): AccessibilityNodeInfo? =
        if (focus == AccessibilityNodeInfo.FOCUS_ACCESSIBILITY && focused != INVALID)
            createAccessibilityNodeInfo(focused)
        else null

    override fun findAccessibilityNodeInfosByText(
        searched: String,
        virtualViewId: Int,
    ): MutableList<AccessibilityNodeInfo> {
        syncKeys()
        val matches = nodes.asSequence()
            .filter { virtualViewId == HOST || it.id == virtualViewId }
            .filter { label(it.key).contains(searched, ignoreCase = true) }
            .mapNotNull { createAccessibilityNodeInfo(it.id) }
            .toMutableList()
        if (virtualViewId == HOST && host.contentDescription?.toString()?.contains(searched, ignoreCase = true) == true)
            createAccessibilityNodeInfo(HOST)?.let { matches.add(0, it) }
        return matches
    }

    override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
        syncKeys()
        if (virtualViewId == HOST) return host.performAccessibilityAction(action, arguments)
        val node = nodes.find { it.id == virtualViewId } ?: return false
        return when (action) {
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                if (!manager.isEnabled || focused == node.id || !host.isShown) false
                else {
                    if (focused != INVALID) sendVirtualEvent(
                        focused, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED,
                    )
                    focused = node.id
                    host.invalidate()
                    sendVirtualEvent(node.id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
                    true
                }
            }
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> {
                if (focused != node.id) false
                else {
                    focused = INVALID
                    host.invalidate()
                    sendVirtualEvent(node.id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
                    true
                }
            }
            AccessibilityNodeInfo.ACTION_CLICK -> activate(node, false)
            AccessibilityNodeInfo.ACTION_LONG_CLICK -> activate(node, true)
            else -> false
        }
    }

    private fun activate(node: VirtualKey, long: Boolean): Boolean {
        if (!host.isShown || !host.isEnabled || !canActivate()) return false
        if (long && (longClick == null || !canLongClick(node.key))) return false
        // Capture the label before the action changes shift/layout. Password clicks omit the
        // targeted label from the emitted event; static focus labels remain usable.
        val privateField = sensitive()
        val description = if (privateField) null else label(node.key)
        val accepted = if (long) longClick?.invoke(node.key) == true else click(node.key)
        if (accepted) sendVirtualEvent(
            node.id,
            if (long) AccessibilityEvent.TYPE_VIEW_LONG_CLICKED else AccessibilityEvent.TYPE_VIEW_CLICKED,
            description,
            privateField,
            includeDescription = !privateField,
        )
        return accepted
    }

    /** Called from View.dispatchHoverEvent; touch exploration never dispatches real key input. */
    fun dispatchHoverEvent(event: MotionEvent): Boolean {
        if (!manager.isEnabled || !manager.isTouchExplorationEnabled) return false
        syncKeys()
        return when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                val previous = hovered
                val next = nodes.firstOrNull { node ->
                    val bounds = keyBounds(node.key)
                    event.x >= bounds.left && event.x < bounds.right &&
                        event.y >= bounds.top && event.y < bounds.bottom
                }?.id ?: INVALID
                updateHovered(next)
                next != INVALID || previous != INVALID
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                val previous = hovered
                updateHovered(INVALID)
                previous != INVALID
            }
            else -> false
        }
    }

    private fun updateHovered(next: Int) {
        if (next == hovered) return
        val previous = hovered
        hovered = next
        // Standard explore-by-touch ordering: enter the new target before exiting the old one.
        if (next != INVALID) sendVirtualEvent(next, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
        if (previous != INVALID) sendVirtualEvent(previous, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
    }

    private fun sendVirtualEvent(
        id: Int,
        type: Int,
        description: String? = nodes.find { it.id == id }?.let { label(it.key) },
        privateField: Boolean = sensitive(),
        includeDescription: Boolean = true,
    ) {
        if (!manager.isEnabled || !host.isAttachedToWindow) return
        val event = AccessibilityEvent.obtain(type).apply {
            setSource(host, id)
            packageName = host.context.packageName
            className = "android.widget.Button"
            isEnabled = host.isEnabled
            isPassword = privateField
            if (includeDescription) contentDescription = description
        }
        host.parent?.requestSendAccessibilityEvent(host, event)
    }

    private fun keyBounds(key: PositionedKey): Rect = key.geometry.run {
        Rect(x, y, x + width, y + height)
    }

    companion object {
        private const val HOST = View.NO_ID
        private const val INVALID = Int.MIN_VALUE

        /** Readable labels for standard modifiers and punctuation, without needing editor text. */
        fun accessibleLabel(key: PositionedKey, visualLabel: String, shiftState: String): String =
            when (key.spec.code) {
                -1 -> "Shift, $shiftState"
                -2 -> if (visualLabel == "ABC") "Letters" else "Symbols and numbers"
                -5 -> "Backspace"
                -6 -> "Alternate symbols, $visualLabel"
                -111 -> "Cursor left"
                -112 -> "Cursor right"
                -120 -> "Change language"
                10 -> "Enter"
                32 -> "Space"
                33 -> "Exclamation mark"
                34 -> "Quotation mark"
                39 -> "Apostrophe"
                44 -> "Comma"
                46 -> "Period"
                58 -> "Colon"
                59 -> "Semicolon"
                63 -> "Question mark"
                else -> visualLabel.ifBlank { key.spec.label }.ifBlank {
                    if (Character.isValidCodePoint(key.spec.code))
                        String(Character.toChars(key.spec.code))
                    else "Function key"
                }
            }
    }
}
