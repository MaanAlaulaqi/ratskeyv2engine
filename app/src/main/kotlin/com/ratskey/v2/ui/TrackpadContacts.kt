package com.ratskey.v2.ui

import kotlin.math.hypot

/** Pointer ownership and timing are independent of key recognition and Android editors. */
internal class TrackpadContacts(
    private val touchSlop: Float,
    private val doubleTapSlop: Float,
    private val doubleTapTimeout: Long,
) {
    data class Delta(val x: Float, val y: Float)

    data class Contact(
        val id: Int,
        var x: Float,
        var y: Float,
        val downX: Float,
        val downY: Float,
        val time: Long,
        var moved: Boolean = false,
    )

    private data class Tap(val x: Float, val y: Float, val up: Long)

    private val contacts = linkedMapOf<Int, Contact>()
    private var anchor: Int? = null
    private var controller: Int? = null
    private var tap: Tap? = null
    private var graceUntil: Long? = null
    var active = false
        private set

    var selecting = false
        private set

    val controllingContact: Contact?
        get() = controller?.let(contacts::get)

    val inGrace: Boolean
        get() = active && contacts.isEmpty()

    fun start(id: Int, x: Float, y: Float, time: Long) {
        reset()
        active = true
        down(id, x, y, time)
    }

    /** True only when a second-finger double tap begins a selection. */
    fun down(id: Int, x: Float, y: Float, time: Long): Boolean {
        if (!active || contacts.containsKey(id) || contacts.size >= 2) return false
        val first = contacts.isEmpty()
        val previous = tap
        val doubleTap =
            !first &&
                anchor != null &&
                previous != null &&
                time - previous.up in 0..doubleTapTimeout &&
                hypot(x - previous.x, y - previous.y) <= doubleTapSlop
        contacts[id] = Contact(id, x, y, x, y, time)
        if (first) anchor = id
        controller = id
        graceUntil = null
        tap = null
        selecting = doubleTap
        return doubleTap
    }

    fun move(id: Int, x: Float, y: Float): Delta? {
        val c = contacts[id] ?: return null
        val delta = Delta(x - c.x, y - c.y)
        c.x = x
        c.y = y
        if (hypot(x - c.downX, y - c.downY) > touchSlop) c.moved = true
        return delta.takeIf { controller == id && (it.x != 0f || it.y != 0f) }
    }

    /** True when releasing the selecting finger ends selection, but leaves trackpad active. */
    fun up(id: Int, time: Long): Boolean {
        val c = contacts.remove(id) ?: return false
        val wasAnchor = id == anchor
        val wasController = id == controller
        val endedSelection = wasController && selecting
        if (wasController) selecting = false
        if (!wasAnchor && !endedSelection && !c.moved && time - c.time in 0..200 && anchor != null)
            tap = Tap(c.x, c.y, time)
        else if (wasController) tap = null
        if (wasAnchor) anchor = contacts.keys.firstOrNull()
        if (wasController) controller = anchor ?: contacts.keys.firstOrNull()
        if (contacts.isEmpty()) graceUntil = time + GRACE_MS
        return endedSelection
    }

    fun expired(time: Long): Boolean = graceUntil?.let { time >= it } == true

    fun reset() {
        contacts.clear()
        anchor = null
        controller = null
        tap = null
        graceUntil = null
        active = false
        selecting = false
    }

    companion object {
        const val GRACE_MS = 80L
    }
}
