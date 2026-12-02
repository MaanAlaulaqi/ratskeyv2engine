package com.ratskey.v2.test

import android.app.Instrumentation
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.GridView
import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.ui.SymbolPicker

/** History permission can change while an existing picker remains open. */
internal object SymbolHistoryAudit {
    fun run(instrumentation: Instrumentation) {
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("symbol_recents", 0)
        val previous = prefs.getString("emotes", null)
        var allowHistory = false
        var inserted = 0
        var picker: SymbolPicker? = null
        lateinit var grid: GridView
        fun findGrid(view: View): GridView? {
            if (view is GridView) return view
            if (view is ViewGroup) for (i in 0 until view.childCount)
                findGrid(view.getChildAt(i))?.let { return it }
            return null
        }
        try {
            instrumentation.runOnMainSync {
                picker = SymbolPicker(context, "emotes", KeyboardTheme.carbon(),
                    { inserted++; true }, {}, {}, allowHistory = { allowHistory })
                grid = checkNotNull(findGrid(checkNotNull(picker)))
            }
            val deadline = SystemClock.uptimeMillis() + 5000
            var ready = false
            while (!ready && SystemClock.uptimeMillis() < deadline) {
                instrumentation.runOnMainSync { ready = grid.count > 0 }
                if (!ready) SystemClock.sleep(20)
            }
            check(ready) { "Symbol history fixture unavailable" }
            instrumentation.runOnMainSync {
                check(grid.performItemClick(null, 0, grid.adapter.getItemId(0)))
                check(inserted == 1 && prefs.getString("emotes", null) == previous)
                allowHistory = true
                check(grid.performItemClick(null, 0, grid.adapter.getItemId(0)))
                val updated = prefs.getString("emotes", null)
                check(inserted == 2 && updated != previous)
                // Simulate NO_PERSONALIZED_LEARNING switching during same-editor restart.
                allowHistory = false
                check(grid.performItemClick(null, 0, grid.adapter.getItemId(0)))
                check(inserted == 3 && prefs.getString("emotes", null) == updated)
            }
        } finally {
            instrumentation.runOnMainSync {
                picker?.close()
                if (previous == null) prefs.edit().remove("emotes").commit()
                else prefs.edit().putString("emotes", previous).commit()
            }
        }
    }
}
