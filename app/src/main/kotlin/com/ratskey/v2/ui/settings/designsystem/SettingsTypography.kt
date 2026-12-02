package com.ratskey.v2.ui.settings.designsystem

import android.content.Context
import android.graphics.Typeface
import android.os.Build

/** Bundled Plus Jakarta Sans for settings chrome only; Android supplies missing-script glyphs. */
internal object SettingsTypography {
    private const val PATH = "fonts/settings/PlusJakartaSans.ttf"
    private val faces = arrayOfNulls<Typeface>(2)

    fun face(context: Context, bold: Boolean): Typeface = synchronized(faces) {
        val index = if (bold) 1 else 0
        faces[index] ?: run {
            val assets = context.applicationContext.assets
            val loaded = try {
                if (Build.VERSION.SDK_INT >= 26) {
                    val weight = if (bold) 650 else 400
                    Typeface.Builder(assets, PATH).setFontVariationSettings("'wght' $weight")
                        .setWeight(weight).build()
                } else {
                    Typeface.create(Typeface.createFromAsset(assets, PATH),
                        if (bold) Typeface.BOLD else Typeface.NORMAL)
                }
            } catch (_: Exception) { null }
            (loaded ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT).also { faces[index] = it }
        }
    }
}
