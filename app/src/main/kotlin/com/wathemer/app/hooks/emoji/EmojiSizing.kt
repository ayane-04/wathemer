// The emoji size choice where WhatsApp draws the set's pictures: in text, in the emoji panel and its tone rows, and as a lone big emoji.
package com.wathemer.app.hooks.emoji

import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.text.style.ImageSpan
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.PopupWindow
import com.wathemer.app.hooks.ActivityLifecycle
import com.wathemer.app.hooks.HookLog
import com.wathemer.app.hooks.ModulePrefs
import com.wathemer.app.hooks.glass.tagKey
import com.wathemer.app.settings.prefs.Prefs
import com.wathemer.app.util.EmojiSets
import com.wathemer.app.util.EmojiShapes
import com.wathemer.app.util.EmojiZoom
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Field
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import kotlin.math.min

internal object EmojiSizing {

    private const val SIZE = "emoji/size"
    private const val WRAP = "emoji/size/wrap"
    private const val LINE = "emoji/size/line"
    private const val CELL = "emoji/size/cell"
    private const val TONES = "emoji/size/tones"
    private const val BIG = "emoji/size/big"
    private const val BIG_BIND = "emoji/size/big/bind"

    private const val PANEL_CELL = "com.whatsapp.expressions.ui.app.tray.expression.emoji.view.EmojiImageView"
    private const val PANEL = "com.whatsapp.expressions.ui.app.tray.expression.emoji.EmojiExpressionsFragment"
    private const val BUBBLE_SIZE = "getBubbleSize"
    private const val EMOJI_TEXT = "getEmojiText"
    private const val SELECTED = "setEmojiSelected"

    /** The choice as WhatsApp last read it; at 100 every picture is drawn as WhatsApp sizes it. */
    @Volatile private var percent = EmojiSets.SIZE_DEFAULT

    /** The bitmap a source last handed WhatsApp on this thread, so the single picture maker can name a copy it makes of it. */
    private val answered = ThreadLocal.withInitial { arrayOfNulls<Bitmap>(1) }

    /** Whether the set's pictures are drawn at any size but WhatsApp's own. */
    val sizing: Boolean get() = percent != EmojiSets.SIZE_DEFAULT

    private val zoom: Float get() = EmojiZoom.zoomOf(percent)

    /** Reads the choice now and again whenever a WhatsApp screen comes back, then hooks each place the set's pictures show. */
    fun install(app: Application, composer: Method?, span: Class<*>?, row: Class<*>?) {
        refresh()
        HookLog.arm(SIZE, "$percent%")
        ActivityLifecycle.onResumed("emojiSize") { refresh() }
        hookMaker(composer)
        hookLine(span)
        hookCell(app.classLoader)
        hookTones(app.classLoader)
        hookBig(row)
    }

    /** Told by a source hook what it just handed WhatsApp on this thread. */
    fun answered(bitmap: Bitmap) {
        answered.get()!![0] = bitmap
    }

    private fun refresh() {
        try {
            val p = ModulePrefs.open()
            p.reload()
            percent = EmojiSets.clampSize(p.getInt(Prefs.KEY_EMOJI_SIZE, EmojiSets.SIZE_DEFAULT))
        } catch (t: Throwable) {
            HookLog.fail("$SIZE/read", t)
        }
    }

    private fun sig(m: Method) = EmojiShapes.Sig(Modifier.isStatic(m.modifiers), m.returnType.typeName, m.parameterTypes.map { it.typeName })

    private fun hook(m: Member, hook: XC_MethodHook, name: String): Boolean = try {
        XposedBridge.hookMethod(m, hook)
        HookLog.arm(name, "${m.declaringClass.name}#${m.name}")
        true
    } catch (t: Throwable) {
        HookLog.fail(name, t)
        false
    }

    // ── The set's pictures as they leave WhatsApp's loader ──

    private fun hookMaker(composer: Method?) {
        val maker = composer?.declaringClass?.declaredMethods?.singleOrNull { m ->
            m != composer && m.returnType == composer.returnType && m.parameterTypes.contentEquals(composer.parameterTypes)
        }
        if (maker == null) {
            HookLog.skip(WRAP, "WhatsApp's single picture maker is not the composer's one twin, so the set's one-picture emoji keep WhatsApp's size")
            return
        }
        maker.isAccessible = true
        hook(maker, MakerHook(), WRAP)
    }

    /** Around the single picture maker: its answer for a picture of the set becomes one that can grow, and a copy it made of one is named. */
    private class MakerHook : XC_MethodHook() {

        override fun beforeHookedMethod(param: MethodHookParam) {
            answered.get()!![0] = null
        }

        override fun afterHookedMethod(param: MethodHookParam) {
            try {
                val slot = answered.get()!!
                val given = slot[0]
                slot[0] = null
                if (given == null && !sizing) return
                val drawable = param.result as? BitmapDrawable ?: return
                if (drawable is SetPicture) return
                val bitmap = drawable.bitmap ?: return
                // WhatsApp draws a dark edge round some pictures into a copy, which its cache keeps in place of the set's own.
                if (given != null && given !== bitmap) EmojiSetRuntime.markCopy(bitmap, given)
                if (!sizing) return
                val shape = EmojiSetRuntime.shapeOf(bitmap)
                if (shape == EmojiZoom.NONE) return
                val res = param.args.getOrNull(0) as? Resources ?: return
                param.result = SetPicture(res, bitmap, shape)
                if (HookLog.isHit(WRAP)) HookLog.hit(WRAP) else HookLog.hit(WRAP, "the first of the set's pictures at $percent%")
            } catch (t: Throwable) {
                HookLog.fail(WRAP, t)
            }
        }
    }

    // ── Text: messages, the input field, reactions and every other label ──

    private fun hookLine(span: Class<*>?) {
        if (span == null || !ImageSpan::class.java.isAssignableFrom(span)) {
            HookLog.skip(LINE, "WhatsApp's emoji span is unresolved, so the set's emoji in text keep WhatsApp's size")
            return
        }
        val getSize = runCatching {
            span.getDeclaredMethod("getSize", Paint::class.java, CharSequence::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Paint.FontMetricsInt::class.java)
        }.getOrNull()
        if (getSize == null) {
            HookLog.skip(LINE, "${span.name} measures nothing of its own, so the set's emoji in text keep WhatsApp's size")
            return
        }
        val metrics = span.declaredFields.singleOrNull { !Modifier.isStatic(it.modifiers) && it.type == Paint.FontMetricsInt::class.java }?.apply { isAccessible = true }
        hook(getSize, LineHook(metrics), LINE)
    }

    /** Before the span measures itself: the set's picture takes the width its zoom needs, and the line's height stays WhatsApp's. */
    private class LineHook(private val metrics: Field?) : XC_MethodHook() {

        override fun beforeHookedMethod(param: MethodHookParam) {
            try {
                val span = param.thisObject as? ImageSpan ?: return
                val picture = span.drawable as? SetPicture ?: return
                val fm = metrics?.get(span) as? Paint.FontMetricsInt
                picture.inLine(zoom, if (fm == null) 0 else fm.descent - fm.ascent)
                if (HookLog.isHit(LINE)) HookLog.hit(LINE) else HookLog.hit(LINE, "the first emoji in text at $percent%, line ${if (fm == null) "unknown, so its box" else "${fm.descent - fm.ascent} px"}")
            } catch (t: Throwable) {
                HookLog.fail(LINE, t)
            }
        }
    }

    // ── The emoji panel: its grid, recents, search and suggestions ──

    private fun hookCell(loader: ClassLoader) {
        val cell = runCatching { Class.forName(PANEL_CELL, false, loader) }.getOrNull()
        val setter = cell?.declaredMethods?.singleOrNull { EmojiShapes.isCellSetter(sig(it)) }
        if (setter == null) {
            HookLog.skip(CELL, "the emoji panel's cell or its setter is not found, so the panel keeps WhatsApp's size")
            return
        }
        setter.isAccessible = true
        hook(setter, CellHook(cell), CELL)
    }

    /** After a panel cell takes its picture: the set's picture grows into the cell's room, and clear of the tone mark where the cell draws one. */
    private class CellHook(private val cell: Class<*>) : XC_MethodHook() {

        @Volatile private var learned = false
        @Volatile private var mark: Field? = null
        @Volatile private var paint: Field? = null

        override fun afterHookedMethod(param: MethodHookParam) {
            try {
                val picture = param.args.getOrNull(1) as? SetPicture ?: return
                val view = param.thisObject as? View ?: return
                if (!learned) learn(view)
                // A cell whose flag could not be told apart keeps every picture off the mark's corner.
                val flagged = mark?.getBoolean(view) ?: true
                // The text field's emoji shortcut row paints its marks clear, so there is nothing to keep off.
                val marked = flagged && (paint?.get(view) as? Paint)?.alpha != 0
                picture.inCell(zoom, marked)
                if (HookLog.isHit(CELL)) HookLog.hit(CELL) else HookLog.hit(CELL, "the first panel cell at $percent%, tone mark flag ${if (mark == null) "not told apart" else mark!!.name}")
            } catch (t: Throwable) {
                HookLog.fail(CELL, t)
            }
        }

        /** The cell's mark paint, and which of its two flags draws the tone mark: the one its selected setter leaves alone, read once on a cell made for it. */
        private fun learn(view: View) {
            learned = true
            try {
                paint = cell.declaredFields.singleOrNull { !Modifier.isStatic(it.modifiers) && it.type == Paint::class.java }?.apply { isAccessible = true }
                val flags = cell.declaredFields.filter { !Modifier.isStatic(it.modifiers) && it.type == Boolean::class.javaPrimitiveType }
                if (flags.size != 2) return
                flags.forEach { it.isAccessible = true }
                val probe = cell.getConstructor(Context::class.java).newInstance(view.context)
                cell.getMethod(SELECTED, Boolean::class.javaPrimitiveType).invoke(probe, true)
                val selected = flags.filter { it.getBoolean(probe) }
                if (selected.size == 1) mark = flags.single { it != selected[0] }
            } catch (t: Throwable) {
                HookLog.fail("$CELL/mark", t)
            }
        }
    }

    // ── The panel's tone rows ──

    private fun hookTones(loader: ClassLoader) {
        val panel = runCatching { Class.forName(PANEL, false, loader) }.getOrNull()
        val popups = panel?.declaredFields?.map { it.type }?.filter { PopupWindow::class.java.isAssignableFrom(it) && it != PopupWindow::class.java }?.distinct().orEmpty()
        if (popups.isEmpty()) {
            HookLog.skip(TONES, "the emoji panel holds no tone popup of its own, so the tone rows keep WhatsApp's size")
            return
        }
        for (popup in popups) {
            val name = "$TONES/${popup.name}"
            val hook = TonesHook(name)
            for (c in popup.declaredConstructors) hook(c, hook, name)
        }
    }

    /** After a tone popup is built: each of the set's pictures in it grows into its view's padding; [name] is the popup's own ledger line. */
    private class TonesHook(private val name: String) : XC_MethodHook() {

        override fun afterHookedMethod(param: MethodHookParam) {
            try {
                val popup = param.thisObject as? PopupWindow ?: return
                val grown = fit(popup.contentView)
                if (grown > 0) {
                    if (HookLog.isHit(name)) HookLog.hit(name) else HookLog.hit(name, "the first popup, $grown pictures at $percent%")
                }
            } catch (t: Throwable) {
                HookLog.fail(name, t)
            }
        }

        private fun fit(v: View?): Int = when (v) {
            is ImageView -> (v.drawable as? SetPicture)?.let { it.at(roomOf(v, it)); 1 } ?: 0
            is ViewGroup -> (0 until v.childCount).sumOf { fit(v.getChildAt(it)) }
            else -> 0
        }

        /** The zoom that keeps the picture's ink inside its image view, from the view's size, padding and scale type. */
        private fun roomOf(v: ImageView, picture: SetPicture): Float {
            val requested = zoom
            if (!(requested > 1f)) return requested
            val lp = v.layoutParams
            val w = if (v.width > 0) v.width else lp?.width ?: 0
            val h = if (v.height > 0) v.height else lp?.height ?: 0
            val cw = w - v.paddingLeft - v.paddingRight
            val ch = h - v.paddingTop - v.paddingBottom
            if (cw <= 0 || ch <= 0) return 1f
            val own = min(picture.intrinsicWidth, picture.intrinsicHeight)
            val drawn = when (v.scaleType) {
                ImageView.ScaleType.FIT_CENTER -> min(cw, ch)
                ImageView.ScaleType.CENTER -> own
                ImageView.ScaleType.CENTER_INSIDE -> min(min(cw, ch), own)
                else -> return 1f
            }
            val cx = v.paddingLeft + cw / 2f
            val cy = v.paddingTop + ch / 2f
            val room = minOf(cx, w - cx, cy, h - cy) - drawn / 2f
            return EmojiZoom.roomZoom(requested, picture.shape, drawn, room)
        }
    }

    // ── A lone big emoji ──

    private fun hookBig(row: Class<*>?) {
        if (row == null) {
            HookLog.skip(BIG, "WhatsApp's big emoji row is unresolved, so a lone emoji keeps WhatsApp's size")
            return
        }
        val methods = row.declaredMethods
        val bubble = methods.singleOrNull { it.name == BUBBLE_SIZE && it.parameterCount == 0 && it.returnType == Int::class.javaPrimitiveType }?.apply { isAccessible = true }
        val shown = methods.singleOrNull { EmojiShapes.isRowShown(sig(it), row.name) }?.apply { isAccessible = true }
        if (bubble == null || shown == null) {
            HookLog.skip(BIG, "${row.name} has no bubble size or no call once its picture shows, so a lone emoji keeps WhatsApp's size")
            return
        }
        hook(shown, ShownHook(row, bubble), BIG)
        val text = methods.singleOrNull { it.name == EMOJI_TEXT && it.parameterCount == 0 && it.returnType == String::class.java }?.apply { isAccessible = true }
        val bind = methods.singleOrNull { EmojiShapes.isRowBind(sig(it)) }?.apply { isAccessible = true }
        val fields = row.declaredFields.filter { !Modifier.isStatic(it.modifiers) }
        val image = fields.singleOrNull { ImageView::class.java.isAssignableFrom(it.type) }?.apply { isAccessible = true }
        val frame = fields.singleOrNull { it.type == FrameLayout::class.java }?.apply { isAccessible = true }
        if (text == null || bind == null || image == null || frame == null) {
            HookLog.skip(BIG_BIND, "${row.name} has no text, bind, picture view or frame to read, so a lone emoji grows once its picture shows")
            return
        }
        hook(bind, BindHook(bubble, text, image, frame), BIG_BIND)
    }

    /** Marks a big emoji's frame this grew, so WhatsApp's own size is given back only where it was changed. */
    private val grownTag = tagKey("wathemer-emoji-size-big")

    /** Gives the big emoji's view and frame the grown side for the set's picture, and gives back WhatsApp's own side where this grew them. */
    private fun size(image: View?, frame: View?, stock: Int, ours: Boolean) {
        val marker = frame ?: image ?: return
        if (ours) {
            resize(listOf(image, frame), EmojiZoom.sideOf(stock, zoom))
            marker.setTag(grownTag, true)
        } else if (marker.getTag(grownTag) == true) {
            resize(listOf(image, frame), stock)
            marker.setTag(grownTag, null)
        }
    }

    /** Sets each view to [side] as WhatsApp sets them to its bubble size, keeping a width that fills its parent. */
    private fun resize(views: List<View?>, side: Int) {
        for (v in views) {
            val lp = v?.layoutParams ?: continue
            val width = if (lp.width == ViewGroup.LayoutParams.MATCH_PARENT) lp.width else side
            if (lp.width == width && lp.height == side) continue
            lp.width = width
            lp.height = side
            v.layoutParams = lp
        }
    }

    /** After the row shows a picture: the set's picture gets the bubble at the chosen size, WhatsApp's own the bubble as it is. */
    private class ShownHook(private val row: Class<*>, private val bubble: Method) : XC_MethodHook() {

        override fun afterHookedMethod(param: MethodHookParam) {
            try {
                val image = param.args.firstOrNull { it is ImageView } as? ImageView ?: return
                val owner = param.thisObject ?: param.args.firstOrNull { row.isInstance(it) } ?: return
                val stock = bubble.invoke(owner) as? Int ?: return
                val ours = image.drawable is SetPicture
                size(image, image.parent as? View, stock, ours)
                if (ours) {
                    if (HookLog.isHit(BIG)) HookLog.hit(BIG) else HookLog.hit(BIG, "the first big emoji at $percent%")
                }
            } catch (t: Throwable) {
                HookLog.fail(BIG, t)
            }
        }
    }

    /** After the row binds a message: its bubble is sized for the set's picture before the picture loads, so the row keeps its height when it arrives. */
    private class BindHook(private val bubble: Method, private val text: Method, private val image: Field, private val frame: Field) : XC_MethodHook() {

        override fun afterHookedMethod(param: MethodHookParam) {
            try {
                val owner = param.thisObject ?: return
                val stock = bubble.invoke(owner) as? Int ?: return
                val ours = sizing && EmojiSetRuntime.draws(text.invoke(owner) as? String)
                size(image.get(owner) as? View, frame.get(owner) as? View, stock, ours)
                if (ours) {
                    if (HookLog.isHit(BIG_BIND)) HookLog.hit(BIG_BIND) else HookLog.hit(BIG_BIND, "the first big emoji sized as it binds, at $percent%")
                }
            } catch (t: Throwable) {
                HookLog.fail(BIG_BIND, t)
            }
        }
    }
}
