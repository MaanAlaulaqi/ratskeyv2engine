package com.ratskey.v2.test

import android.app.Instrumentation
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.ratskey.v2.data.FontCatalog
import com.ratskey.v2.data.SymbolDensity
import com.ratskey.v2.data.ThemeStore
import com.ratskey.v2.data.TrailStyle
import com.ratskey.v2.ui.ThemeManagerActivity

/** Drives the actual profile editor through accessibility instead of calling editor internals. */
internal object PersonalizationEditorAudit {
    fun run(instrumentation: Instrumentation, report: StringBuilder) {
        val store = ThemeStore(instrumentation.targetContext)
        val active = store.active()
        val before = store.profiles()
        val suffix = SystemClock.uptimeMillis()
        val cancelled = "PN04 discard $suffix"
        val saved = "PN04 save $suffix"
        val randomized = "PN05 random $suffix"
        val activated = "PN06 activate $suffix"
        val randomFork = "RC8 random fork $suffix"
        val manager = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, ThemeManagerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        val ui = EditorUi(instrumentation)

        fun assertUnchanged() {
            check(store.active() == active) { "Draft changed the active profile" }
            check(store.profiles() == before) { "Draft changed persisted profiles" }
        }

        fun create(name: String) {
            ui.click("+ Create custom profile")
            ui.setText(name)
            ui.click("Save")
            ui.await("editor title $name") { ui.visibleName(name) }
            assertUnchanged()
            check(store.original(name) == null) { "Draft persisted an original before Save" }
        }

        try {
            create(cancelled)
            ui.click("Trails", scroll = "HorizontalScrollView")
            ui.click("Style · ", prefix = true, scroll = "ScrollView")
            ui.click("Dotted", scroll = "ListView")
            assertUnchanged()
            ui.click("Cancel", scroll = "ScrollView")
            ui.click("Discard")
            ui.await("return to library") { ui.visibleName("+ Create custom profile") }
            assertUnchanged()
            check(store.original(cancelled) == null)
            report.appendLine("PASS creating and discarding a custom appearance draft does not alter the library or active profile")

            create(saved)
            ui.click("Keyboard background", prefix = true, scroll = "ScrollView")
            val originalHex = ui.controlText("#", prefix = true)
            ui.setText("#ABCDEF")
            ui.click("Cancel")
            ui.click("Keyboard background", prefix = true, scroll = "ScrollView")
            check(ui.controlText("#", prefix = true) == originalHex) { "Cancel changed the role draft" }
            ui.setText("#123456")
            ui.click("Linear", scroll = "ScrollView")
            ui.setProgress("Angle", 137f)
            ui.requireControl("Gradient preview")
            ui.requireControl("Stop 1 · 0%", prefix = true)
            ui.screenshot("color-role-sheet")
            ui.click("Apply")
            assertUnchanged()
            val keyId = if (active.appearance.candidateFont.id == "courier-prime") "amiri" else "courier-prime"
            val candidateId = if (keyId == "courier-prime") "amiri" else "courier-prime"
            ui.click("Fonts", scroll = "HorizontalScrollView")
            ui.click(FontCatalog.label(active.appearance.keyFont.id) + "  ›", scroll = "ScrollView")
            ui.click(FontCatalog.label(keyId) + " · ", prefix = true, scroll = "ListView")
            ui.await("selected key font") { ui.visibleName(FontCatalog.label(keyId) + "  ›") }
            ui.click(FontCatalog.label(active.appearance.candidateFont.id) + "  ›", scroll = "ScrollView")
            ui.click(FontCatalog.label(candidateId) + " · ", prefix = true, scroll = "ListView")
            ui.requireControl(FontCatalog.label(candidateId) + "  ›")
            ui.screenshot("font-$candidateId")
            ui.requireControl(FontCatalog.label(keyId) + "  ›")
            ui.screenshot("font-$keyId")
            ui.click("Default (all languages)", scroll = "ScrollView")
            ui.click("العربية", scroll = "ListView")
            ui.click(FontCatalog.label(keyId) + "  ›", scroll = "ScrollView")
            ui.click("Cairo · ", prefix = true, scroll = "ListView")
            ui.requireControl("Cairo  ›")
            ui.requireControl("Use default key font") { it.isEnabled }
            ui.requireControl("Use default candidate font") { !it.isEnabled }
            ui.click("Use default key font", scroll = "ScrollView")
            ui.requireControl("Use default key font") { !it.isEnabled }
            ui.click(FontCatalog.label(keyId) + "  ›", scroll = "ScrollView")
            ui.click("Amiri · ", prefix = true, scroll = "ListView")
            ui.screenshot("arabic-language-font")
            ui.click("العربية", scroll = "ScrollView")
            ui.click("Default (all languages)", scroll = "ListView")
            ui.requireControl(FontCatalog.label(keyId) + "  ›")
            ui.requireControl("Glow on key labels") { it.isCheckable }
            if (!active.appearance.textGlow.keys) ui.click("Glow on key labels", scroll = "ScrollView")
            if (!active.appearance.textGlow.hints) ui.click("Glow on secondary hints", scroll = "ScrollView")
            if (!active.appearance.textGlow.candidates) ui.click("Glow on candidates & toolbar", scroll = "ScrollView")
            ui.setProgress("Glow radius (dp ×10)", 30f)
            ui.setProgress("Glow intensity (%)", 80f)
            ui.screenshot("text-glow")
            ui.click("Keys", scroll = "HorizontalScrollView")
            ui.setProgress("Corner radius (dp ×10)", 90f)
            ui.click("Trails", scroll = "HorizontalScrollView")
            ui.click("Style · ", prefix = true, scroll = "ScrollView")
            ui.click("Neon", scroll = "ListView")
            ui.requireControl("Style · Neon  ›")
            ui.screenshot("trail-neon")
            ui.click("Second finger", scroll = "ScrollView")
            ui.click("Style · ", prefix = true, scroll = "ScrollView")
            ui.click("Emoji", scroll = "ListView")
            ui.requireControl("Style · Emoji  ›")
            ui.screenshot("trail-emoji")
            ui.click("Density", scroll = "HorizontalScrollView")
            ui.click("Density · ", prefix = true, scroll = "ScrollView")
            ui.click("Comfortable", scroll = "ListView")
            ui.requireControl("Density · Comfortable  ›")
            ui.screenshot("density")
            assertUnchanged()
            ui.click("Save", scroll = "ScrollView")
            ui.await("saved profile stays in editor") {
                ui.visibleName(saved) && store.profiles().any { it.name == saved }
            }
            ui.requireControl("Save") { it.isEnabled }
            ui.requireControl("Apply") { it.isEnabled }
            val stored = store.profiles().single { it.name == saved }
            val appearance = stored.appearance
            check(stored.deck == 0xff123456.toInt())
            check(stored.deckFill.mode == com.ratskey.v2.data.FillMode.LINEAR && stored.deckFill.angle == 137)
            report.appendLine("PASS role color sheet cancellation, exact hex, gradient mode and angle apply only to the draft")
            check(appearance.keyFont.id == keyId) { "Key font not saved: ${appearance.keyFont}" }
            check(appearance.candidateFont.id == candidateId) { "Candidate font not saved: ${appearance.candidateFont}" }
            check(appearance.languageFonts["ar"]?.keyFont?.id == "amiri")
            check(appearance.languageFonts["ar"]?.candidateFont == null)
            check(appearance.keyFontFor("en").id == keyId)
            report.appendLine("PASS language-specific font editor inheritance, reset, Arabic preview and persistent override")
            check(appearance.keys.radiusDp == 9f) { "Key radius not saved: ${appearance.keys.radiusDp}" }
            check(appearance.firstTrail.style == TrailStyle.NEON)
            check(appearance.secondTrail.style == TrailStyle.EMOJI)
            check(appearance.density == SymbolDensity.COMFORTABLE)
            check(appearance.textGlow.keys && appearance.textGlow.hints && appearance.textGlow.candidates)
            check(appearance.textGlow.radiusDp == 3f && appearance.textGlow.intensity == 80)
            check(store.original(saved) == active.copy(name = saved)) { "Reset baseline changed with edits" }
            check(store.active() == active)
            check(store.profiles().filterNot { it.name == saved } == before)
            report.appendLine("PASS explicit inactive Save persists Arabic and typewriter fonts, key visuals, independent finger styles, text glow and density; original profile is untouched")
            // Roll from an existing custom profile. Saving the roll must name a new
            // profile, and the carefully edited source must remain byte-for-byte unchanged.
            ui.click("Randomize", scroll = "HorizontalScrollView")
            ui.click("Randomize preview", scroll = "ScrollView")
            ui.requireControl("Randomized preview · 1")
            check(store.profiles().single { it.name == saved } == stored)
            ui.click("Save", scroll = "ScrollView")
            ui.requireControl("Save as new profile")
            ui.setText(randomFork)
            ui.click("Save")
            ui.await("random fork named and saved without leaving editor") {
                ui.visibleName(randomFork) && store.profiles().any { it.name == randomFork }
            }
            check(store.profiles().single { it.name == saved } == stored)
            check(store.original(saved) == active.copy(name = saved))
            check(store.original(randomFork) == stored.copy(name = randomFork))
            check(store.active() == active)
            ui.click("Cancel", scroll = "ScrollView")
            ui.await("clean saved editor returns to library without a discard prompt") { ui.visibleName("+ Create custom profile") }
            report.appendLine("PASS randomizing an existing profile forks a named draft and saves separately without altering the source or closing the editor")
            store.delete(randomFork)
            store.delete(saved)
            assertUnchanged()

            // Library Randomize starts a preview only. Undo gets back to the active copy
            // so the locked values can be checked against a known, persisted baseline.
            fun beginRandomizedDraft() {
                ui.click("Randomize appearance", scroll = "ScrollView")
                ui.requireControl("Randomized preview · 1")
                assertUnchanged()
                ui.requireControl("Undo") { it.isEnabled }
                ui.click("Undo", scroll = "ScrollView")
                ui.requireControl("Previous preview restored")
                ui.requireControl("Undo") { !it.isEnabled }
                ui.click("Lock fonts & typography", scroll = "ScrollView")
                ui.click("Lock keys", scroll = "ScrollView")
                ui.requireControl("Lock fonts & typography") { it.isCheckable && it.isChecked }
                ui.requireControl("Lock keys") { it.isCheckable && it.isChecked }
            }

            fun reroll(number: Int) {
                ui.click("Reroll", scroll = "ScrollView")
                ui.requireControl("Randomized preview · $number")
                ui.requireControl("Undo") { it.isEnabled }
                ui.requireControl("Lock fonts & typography") { it.isChecked }
                ui.requireControl("Lock keys") { it.isChecked }
                assertUnchanged()
            }

            beginRandomizedDraft()
            val remainingLocks = listOf("Lock colors", "Lock trails", "Lock density")
            remainingLocks.forEach { label ->
                ui.click(label, scroll = "ScrollView")
                ui.requireControl(label) { it.isChecked }
            }
            ui.requireControl("Reroll") { !it.isEnabled }
            ui.screenshot("all-locks-reroll-disabled")
            remainingLocks.forEach { label ->
                ui.click(label, scroll = "ScrollView")
                ui.requireControl(label) { !it.isChecked }
            }
            ui.requireControl("Reroll") { it.isEnabled }
            report.appendLine("PASS all five category locks disable Reroll; unlocking re-enables it")
            reroll(2)
            ui.screenshot("random-locks")
            ui.requireControl("Randomized preview · 2")
            ui.screenshot("random-preview")
            // Compare visible preview controls before and after undoing a subsequent roll.
            ui.click("Colors", scroll = "HorizontalScrollView")
            ui.click("Keyboard background", prefix = true, scroll = "ScrollView")
            val previewColor = ui.controlText("#", prefix = true)
            ui.click("Cancel")
            ui.click("Randomize", scroll = "HorizontalScrollView")
            reroll(3)
            ui.click("Undo", scroll = "ScrollView")
            ui.requireControl("Previous preview restored")
            ui.requireControl("Undo") { !it.isEnabled }
            ui.click("Colors", scroll = "HorizontalScrollView")
            ui.click("Keyboard background", prefix = true, scroll = "ScrollView")
            check(ui.controlText("#", prefix = true) == previewColor) {
                "Undo did not restore the previous preview color"
            }
            ui.click("Cancel")
            assertUnchanged()
            ui.click("Cancel", scroll = "ScrollView")
            ui.click("Discard")
            ui.await("random draft discarded") { ui.visibleName("+ Create custom profile") }
            assertUnchanged()
            report.appendLine("PASS random preview reroll, locks, undo and discard leave active and persisted profiles unchanged")

            beginRandomizedDraft()
            reroll(2)
            ui.click("Save as new", scroll = "ScrollView")
            ui.requireControl("Save as new profile")
            ui.setText(randomized)
            assertUnchanged()
            ui.click("Save")
            ui.await("randomized profile saved in editor") {
                ui.visibleName(randomized) && store.profiles().any { it.name == randomized }
            }
            ui.click("Cancel", scroll = "ScrollView")
            ui.await("clean randomized editor returns to library") { ui.visibleName("+ Create custom profile") }
            val randomProfile = store.profiles().single { it.name == randomized }
            check(store.original(randomized) == active.copy(name = randomized))
            check(randomProfile.appearance.keyFont == active.appearance.keyFont)
            check(randomProfile.appearance.candidateFont == active.appearance.candidateFont)
            check(randomProfile.appearance.typography == active.appearance.typography)
            check(randomProfile.appearance.keys == active.appearance.keys)
            check(store.active() == active)
            check(store.profiles().filterNot { it.name == randomized } == before)
            report.appendLine("PASS randomized Save as new persists an inactive profile and preserves locked key visuals and typography")
            store.delete(randomized)
            assertUnchanged()

            create(activated)
            ui.click("Density", scroll = "HorizontalScrollView")
            ui.click("Density · ", prefix = true, scroll = "ScrollView")
            val activationDensity = if (active.appearance.density == SymbolDensity.COMFORTABLE) {
                ui.click("Compact", scroll = "ListView")
                SymbolDensity.COMPACT
            } else {
                ui.click("Comfortable", scroll = "ListView")
                SymbolDensity.COMFORTABLE
            }
            assertUnchanged()
            ui.click("Apply", scroll = "ScrollView")
            ui.await("applied profile stays in editor") { ui.visibleName(activated) && store.active().name == activated }
            val activatedProfile = store.profiles().single { it.name == activated }
            check(activatedProfile == store.active())
            check(activatedProfile.appearance.density == activationDensity)
            check(store.original(activated) == active.copy(name = activated))
            check(store.profiles().filterNot { it.name == activated } == before)
            ui.screenshot("saved-active")
            // Apply updates the save snapshot. Back from an unchanged persisted editor
            // returns directly to the gallery, not to a false unsaved-changes prompt.
            ui.click("Cancel", scroll = "ScrollView")
            ui.await("applied profile in library") { ui.visibleName("+ Create custom profile") }
            store.select(active.name)
            store.delete(activated)
            assertUnchanged()
            report.appendLine("PASS explicit Apply persists appearance, selects the intended profile and stays in editor")
        } finally {
            store.delete(cancelled)
            store.delete(randomFork)
            store.delete(saved)
            store.delete(randomized)
            store.delete(activated)
            if (store.active() != active) store.select(active.name)
            instrumentation.runOnMainSync { manager.finish() }
            instrumentation.waitForIdleSync()
        }
        assertUnchanged()
    }

    /** Focused large-text/landscape pass; the caller owns device configuration and restoration. */
    fun runCompact(instrumentation: Instrumentation, report: StringBuilder) {
        val store = ThemeStore(instrumentation.targetContext)
        val active = store.active()
        val before = store.profiles()
        val manager = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, ThemeManagerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        val ui = EditorUi(instrumentation)
        try {
            val config = manager.resources.configuration
            check(config.orientation == Configuration.ORIENTATION_LANDSCAPE && config.fontScale >= 1.45f) {
                "Compact audit requires landscape at 1.5× text; orientation=${config.orientation}, fontScale=${config.fontScale}"
            }
            ui.click("Randomize appearance", scroll = "ScrollView")
            ui.requireControl("Randomized preview · 1")
            ui.requireControl("Reroll") { it.isEnabled }
            ui.click("Lock keys", scroll = "ScrollView")
            ui.requireControl("Lock keys") { it.isCheckable && it.isChecked }
            ui.click("Lock density", scroll = "ScrollView")
            ui.requireControl("Lock density") { it.isChecked }
            ui.screenshot("compact-lock-controls")
            ui.click("Reroll", scroll = "ScrollView")
            ui.requireControl("Randomized preview · 2")
            ui.requireControl("Undo") { it.isEnabled }
            ui.screenshot("compact-reroll-controls")
            ui.requireControl("Lock keys") { it.isChecked }
            ui.requireControl("Lock density") { it.isChecked }

            // The entire editor, including both transactional outcomes, must remain reachable.
            ui.requireControl("Save as new") { it.isEnabled }
            ui.requireControl("Save") { it.isEnabled }
            ui.requireControl("Apply") { it.isEnabled }
            ui.click("Save", scroll = "ScrollView")
            ui.requireControl("Save as new profile")
            ui.click("Cancel")
            ui.requireControl("Cancel") { it.isEnabled }
            ui.screenshot("compact-save-footer")
            check(store.active() == active && store.profiles() == before)
            ui.click("Cancel", scroll = "ScrollView")
            ui.click("Discard")
            ui.await("compact random draft discarded") { ui.visibleName("+ Create custom profile") }
            check(store.active() == active && store.profiles() == before)
            report.appendLine("PASS large-text landscape editor scrolls to reroll, locks, all save actions and Cancel; random draft remains unsaved")
        } finally {
            instrumentation.runOnMainSync { manager.finish() }
            instrumentation.waitForIdleSync()
        }
    }

    private class EditorUi(private val instrumentation: Instrumentation) {
        private val automation = instrumentation.uiAutomation

        fun screenshot(name: String) {
            instrumentation.waitForIdleSync()
            val bitmap = checkNotNull(automation.takeScreenshot()) { "Missing screenshot: $name" }
            try {
                instrumentation.targetContext.openFileOutput("instrument-personalization-$name.png", 0).use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "Screenshot failed: $name" }
                }
            } finally {
                bitmap.recycle()
            }
        }

        private fun walk(root: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
            yield(root)
            for (i in 0 until root.childCount) root.getChild(i)?.let { yieldAll(walk(it)) }
        }

        private fun nodes() = automation.windows.sortedByDescending { it.layer }.asSequence()
            .mapNotNull { it.root }
            .filter { it.packageName?.toString() == instrumentation.targetContext.packageName }
            .flatMap { walk(it) }
            .filter { it.isVisibleToUser }

        private fun labels(node: AccessibilityNodeInfo) =
            listOfNotNull(node.text?.toString(), node.contentDescription?.toString())

        fun visibleName(label: String) = nodes().any { labels(it).any { text -> text.equals(label, ignoreCase = true) } }

        fun await(description: String, predicate: () -> Boolean) {
            val until = SystemClock.uptimeMillis() + 15_000
            while (SystemClock.uptimeMillis() < until) {
                if (predicate()) return
                SystemClock.sleep(100)
            }
            error("Timed out waiting for $description; visible: ${nodes().flatMap { labels(it).asSequence() }.take(40).toList()}")
        }

        private fun clickNode(node: AccessibilityNodeInfo): Boolean {
            var target: AccessibilityNodeInfo? = node
            while (target != null) {
                if (target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                target = target.parent
            }
            return false
        }

        private fun scrollNodes(classSuffix: String, forward: Boolean): Boolean =
            nodes().filter {
                it.isScrollable && it.className?.toString()?.endsWith(classSuffix) == true &&
                    // HorizontalScrollView is not the body ScrollView.
                    (classSuffix != "ScrollView" || !it.className.toString().endsWith("HorizontalScrollView"))
            }.any {
                it.performAction(if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            }

        fun click(label: String, prefix: Boolean = false, scroll: String? = null) {
            var forward = true
            await("click $label") {
                val clicked = nodes().filter { node ->
                    labels(node).any { if (prefix) it.startsWith(label, ignoreCase = true) else it.equals(label, ignoreCase = true) }
                }.any(::clickNode)
                if (clicked) {
                    instrumentation.waitForIdleSync()
                    return@await true
                }
                if (scroll != null && !scrollNodes(scroll, forward)) {
                    forward = !forward
                    scrollNodes(scroll, forward)
                }
                SystemClock.sleep(200)
                false
            }
        }

        fun requireControl(
            label: String,
            prefix: Boolean = false,
            condition: (AccessibilityNodeInfo) -> Boolean = { true },
        ): AccessibilityNodeInfo {
            var found: AccessibilityNodeInfo? = null
            var forward = true
            await("control $label") {
                found = nodes().firstOrNull { node ->
                    labels(node).any {
                        if (prefix) it.startsWith(label, ignoreCase = true)
                        else it.equals(label, ignoreCase = true)
                    } && condition(node)
                }
                if (found != null) return@await true
                if (!scrollNodes("ScrollView", forward)) {
                    forward = !forward
                    scrollNodes("ScrollView", forward)
                }
                SystemClock.sleep(200)
                false
            }
            return checkNotNull(found)
        }

        fun controlText(label: String, prefix: Boolean = false): String {
            val node = requireControl(label, prefix)
            return checkNotNull(node.text?.toString() ?: node.contentDescription?.toString())
        }

        fun setText(value: String) {
            await("enter profile name") {
                nodes().firstOrNull { it.isEditable }?.performAction(
                    AccessibilityNodeInfo.ACTION_SET_TEXT,
                    Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
                ) == true
            }
        }

        fun setProgress(label: String, value: Float) {
            var forward = true
            await("set $label to $value") {
                val changed = nodes().firstOrNull { it.contentDescription?.toString() == label }
                    ?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id,
                        Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value) }) == true
                if (changed) {
                    instrumentation.waitForIdleSync()
                    return@await true
                }
                if (!scrollNodes("ScrollView", forward)) {
                    forward = !forward
                    scrollNodes("ScrollView", forward)
                }
                SystemClock.sleep(200)
                false
            }
        }
    }
}
