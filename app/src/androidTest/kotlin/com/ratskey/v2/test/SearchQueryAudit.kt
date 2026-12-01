package com.ratskey.v2.test

import android.content.Context
import android.view.KeyEvent
import android.view.inputmethod.ExtractedTextRequest
import com.ratskey.v2.ime.SearchQueryConnection

/** Invoke on the main thread from the dedicated instrumentation runner. */
internal object SearchQueryAudit {
    fun run(context: Context) {
        val changes = mutableListOf<String>()
        val query = SearchQueryConnection(context, onChanged = { _, after -> changes.add(after.text) })
        check(query.setComposingText("smil", 1))
        check(query.setComposingText("smile", 1))
        check(query.finishComposingText())
        query.flushChanges()
        check(query.text == "smile")
        check(changes == listOf("smile"))
        check(query.setSelection(0, 5))
        check(query.commitText("cat", 1))
        check(query.text == "cat")
        query.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        check(query.text == "ca")
        check(query.commitText("🐈", 1))
        query.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        check(query.text == "ca")
        val extracted = query.getExtractedText(ExtractedTextRequest(), 0) ?: error("Missing local snapshot")
        check(extracted.text.toString() == "ca")
        check(extracted.selectionStart == 2)
        check(!query.performContextMenuAction(android.R.id.paste))
        query.close()
        check(query.text.isEmpty())
        check(query.getExtractedText(ExtractedTextRequest(), 0) == null)
        val count = changes.size
        query.flushChanges()
        check(changes.size == count)
    }
}
