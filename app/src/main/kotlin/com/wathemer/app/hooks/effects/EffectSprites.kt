// The bitmaps an effect draws: shipped art from the module's resources, and glows, stars and emoji drawn once per play.
package com.wathemer.app.hooks.effects

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import com.wathemer.app.BuildConfig
import com.wathemer.app.hooks.EffectsOverlays

internal object EffectSprites {

    private val BALLOONS = arrayOf("red", "yellow", "blue", "pink", "green", "purple", "orange")

    /** Burst colours for fireworks, powder and sparks: gold, red, cyan, magenta, green. */
    private val BURST = intArrayOf(0xFFCE5A, 0xFF5660, 0x60D6FF, 0xFF6ED6, 0x82FF96)

    /** Powder colours: magenta, yellow, blue, green, orange. */
    private val POWDER = intArrayOf(0xE6288C, 0xFFCD1E, 0x1E96FF, 0x3CC85A, 0xFF781E)

    /** Where the balloon art ties off, as a fraction of its height; the string hangs below it. */
    private const val BALLOON_KNOT = 0.548f

    /** The sprites of [kind], or null when shipped art it needs is missing; [emoji] is the code point of a laugh. */
    fun load(kind: Fx, moduleRes: Resources?, density: Float, emoji: Int): Array<Sprite>? = when (kind) {
        Fx.BALLOONS -> art(moduleRes, BALLOONS.map { "mfx_balloon_$it" }, BALLOON_KNOT)
        Fx.COINS -> art(moduleRes, listOf("mfx_coin", "mfx_bill"), 0.5f)
        Fx.POWDER -> powder(moduleRes)
        Fx.FIREWORKS -> Array(8) { i ->
            when {
                i < 5 -> Sprite(spark(64, BURST[i]))
                i == 5 -> Sprite(spark(64, 0xFFFFFF))
                i == 6 -> Sprite(glow(160, 0xFFE9B0))
                else -> Sprite(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) })
            }
        }
        Fx.EMBERS -> arrayOf(Sprite(ember(48, 0xFFE9A6, 0xFFB43C)), Sprite(ember(48, 0xFFB43C, 0xFF6A1E)), Sprite(ember(48, 0xFF7A2E, 0xE0301E)), Sprite(glow(256, 0xFF8A2E)))
        Fx.LAUGH -> arrayOf(Sprite(emojiBitmap(emoji.takeIf { it != 0 } ?: 0x1F602, 256)))
        Fx.FLAKES -> arrayOf(
            Sprite(EffectsOverlays.softDisc(density)),
            Sprite(EffectsOverlays.crystal(density, 0.55f, 0.30f, FLAKE_WHITE)),
            Sprite(EffectsOverlays.crystal(density, 0.68f, 0.24f, FLAKE_WHITE)),
        )
        Fx.GLINTS -> arrayOf(Sprite(star(128, 0xFFD25A, 0xFFF6D8)), Sprite(star(96, 0xFFE9A6, 0xFFFFFF)), Sprite(glow(48, 0xFFE9A6)))
        Fx.GLOW_WARM -> arrayOf(Sprite(glow(256, 0xFFA43C)))
        Fx.SPARKS_GOLD -> arrayOf(Sprite(glow(48, 0xFFC64D)), Sprite(star(64, 0xFFC64D, 0xFFF1C2)))
    }

    /** White one step off pure white, which no colour seed holds, so the user's text colour cannot recolour a flake. */
    private const val FLAKE_WHITE = 0xFFFEFEFE.toInt()

    private fun decode(res: Resources, name: String): Bitmap? {
        val id = res.getIdentifier(name, "drawable", BuildConfig.APPLICATION_ID)
        if (id == 0) return null
        return BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inScaled = false })
    }

    private fun art(res: Resources?, names: List<String>, pivotY: Float): Array<Sprite>? {
        if (res == null) return null
        val out = ArrayList<Sprite>(names.size)
        for (n in names) out += Sprite(decode(res, n) ?: return null, 0.5f, pivotY)
        return out.toTypedArray()
    }

    /** Five powder puffs tinted from the one white puff, then a grain for each colour. */
    private fun powder(res: Resources?): Array<Sprite>? {
        val puff = decode(res ?: return null, "mfx_powder") ?: return null
        val out = ArrayList<Sprite>(10)
        for (c in POWDER) out += Sprite(tint(puff, c))
        for (c in POWDER) out += Sprite(glow(32, c))
        return out.toTypedArray()
    }

    private fun tint(src: Bitmap, rgb: Int): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.colorFilter = LightingColorFilter(0xFF000000.toInt() or rgb, 0)
        Canvas(out).drawBitmap(src, 0f, 0f, p)
        return out
    }

    private fun argb(a: Int, rgb: Int) = Color.argb(a, (rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF)

    /** A soft round glow of [rgb] fading to clear. */
    private fun glow(size: Int, rgb: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = size / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            c, c, c,
            intArrayOf(argb(255, rgb), argb(190, rgb), argb(60, rgb), argb(0, rgb)),
            floatArrayOf(0f, 0.2f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        Canvas(b).drawCircle(c, c, c, p)
        return b
    }

    /** A bright dot with a white-hot core, for fireworks sparks. */
    private fun spark(size: Int, rgb: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = size / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            c, c, c,
            intArrayOf(argb(255, 0xFFFFFF), argb(245, 0xFFFFFF), argb(210, rgb), argb(70, rgb), argb(0, rgb)),
            floatArrayOf(0f, 0.12f, 0.3f, 0.62f, 1f),
            Shader.TileMode.CLAMP,
        )
        Canvas(b).drawCircle(c, c, c, p)
        return b
    }

    /** An ember: hot [core] fading through [edge] to clear. */
    private fun ember(size: Int, core: Int, edge: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = size / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            c, c, c,
            intArrayOf(argb(255, core), argb(235, core), argb(160, edge), argb(0, edge)),
            floatArrayOf(0f, 0.22f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        Canvas(b).drawCircle(c, c, c, p)
        return b
    }

    /** A four-pointed sparkle, [rgb] at the tips and [core] through the middle, on a soft halo of the same gold. */
    private fun star(size: Int, rgb: Int, core: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        val c = size / 2f
        val r = size * 0.42f
        val halo = Paint(Paint.ANTI_ALIAS_FLAG)
        halo.shader = RadialGradient(
            c, c, size * 0.5f,
            intArrayOf(argb(120, rgb), argb(40, rgb), argb(0, rgb)),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(c, c, size * 0.5f, halo)
        val path = Path()
        path.moveTo(c, c - r)
        path.quadTo(c, c, c + r, c)
        path.quadTo(c, c, c, c + r)
        path.quadTo(c, c, c - r, c)
        path.quadTo(c, c, c, c - r)
        path.close()
        val soft = Paint(Paint.ANTI_ALIAS_FLAG)
        soft.shader = LinearGradient(c, c - r, c, c + r, argb(255, rgb), argb(255, rgb), Shader.TileMode.CLAMP)
        soft.maskFilter = BlurMaskFilter(size * 0.035f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(path, soft)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.shader = LinearGradient(c, c - r, c, c + r, intArrayOf(argb(255, core), argb(255, rgb), argb(255, core)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawPath(path, fill)
        return b
    }

    /** The emoji [cp] as the system emoji font draws it, centred on a square bitmap. */
    private fun emojiBitmap(cp: Int, size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.textSize = size * 0.78f
        p.textAlign = Paint.Align.CENTER
        val text = String(Character.toChars(cp))
        Canvas(b).drawText(text, size / 2f, size / 2f - (p.descent() + p.ascent()) / 2f, p)
        return b
    }
}
