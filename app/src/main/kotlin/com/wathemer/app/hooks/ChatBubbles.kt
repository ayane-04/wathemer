// A chat theme's bubble colours and shape: on solid bubbles the factory's drawable is swapped for the chat's copy, under glass the glass hook asks for the shape.
// The chat comes from the factory's own Context, never a foreground pointer; unresolved means untouched.
package com.wathemer.app.hooks

import android.app.Application
import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import com.wathemer.app.hooks.dexkit.Deobfuscator
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.Executors

object ChatBubbles {

    /** Above the main look's hooks on the same methods, so it runs after them. */
    private const val AFTER_MAIN_HOOKS = 100

    @Volatile private var failedOnce = false
    @Volatile private var sideFailedOnce = false
    @Volatile private var prewarmFailedOnce = false
    @Volatile private var ownerSeen = false
    @Volatile private var ownerMissed = false

    /** True once the glass hook asks this object for chat shapes, so a look's glass sides are worth working out ahead of its first row. */
    @Volatile private var glassArmed = false

    /** From a hooked call's receiver to the Context its chat is keyed by; set at install, null leaves bubbles alone. */
    @Volatile private var route: Route? = null

    /** One daemon thread that loads packs ahead of the first rows; the caches it fills are built for pool threads. */
    private val packWorker by lazy {
        Executors.newSingleThreadExecutor { r -> Thread(r, "WaThemer.ChatPacks").apply { isDaemon = true } }
    }

    /** Either the receiver is a row view, or a holder field leads to an object whose one Context field is the owner. */
    private class Route(private val holder: Field?, private val context: Field?, val label: String) {
        fun contextOf(target: Any): Context? {
            if (context == null) return (target as? View)?.context
            val base = if (holder == null) target else holder.get(target) ?: return null
            return context.get(base) as? Context
        }
    }

    /** Armed only while Chat themes is on and the bubbles are solid; under glass bubbles only [installUnderGlass] runs. */
    fun install(app: Application, classLoader: ClassLoader) {
        if (!ChatThemes.bubblesFollow) {
            HookLog.skip("install/ChatBubbles", if (ChatThemes.enabled) "glass draws the bubbles" else "Chat themes is off")
            return
        }
        val main = Deobfuscator.loadBubbleDrawableMethod(app, classLoader)
        if (main == null) {
            HookLog.skip("install/ChatBubbles", "bubble drawable method unresolved")
            return
        }
        val found = armRoute(main) ?: return
        // The main look loads the packs only when it names a shape; a chat theme may name one it does not.
        BubbleShapes.ensureModuleResources(app)
        hookDrawable(main, directionArg = 0, shapes = true)
        // The date pill and the media border take the bubble colour too, and carry no shape.
        Deobfuscator.loadBalloonDateDrawableMethod(app, classLoader)?.let { hookDrawable(it, directionArg = 0, shapes = false) }
        Deobfuscator.loadBalloonBorderDrawableMethod(app, classLoader)?.let { hookDrawable(it, directionArg = 1, shapes = false) }
        Deobfuscator.loadBalloonInsetMethod(app, classLoader)?.let { hookInset(it, underGlass = false) }
        Deobfuscator.saveCache()
        HookLog.arm("chat/bubbles", "${main.name}, owner ${found.label}")
    }

    /** Armed from the glass hook once it is in: it draws the bubbles, so this only finds the chat for it and pads the chat's own shape. */
    fun installUnderGlass(app: Application, classLoader: ClassLoader, main: Method): Boolean {
        if (!ChatThemes.enabled) return false
        // Called from inside the glass hook's install, which a throw here would take down with it.
        return try {
            val found = armRoute(main) ?: return false
            BubbleShapes.ensureModuleResources(app)
            Deobfuscator.loadBalloonInsetMethod(app, classLoader)?.let { hookInset(it, underGlass = true) }
            Deobfuscator.saveCache()
            HookLog.arm("chat/glassBubbles", "owner ${found.label}")
            glassArmed = true
            true
        } catch (t: Throwable) {
            route = null
            glassArmed = false
            HookLog.fail("install/ChatBubbles", t)
            false
        }
    }

    /** Keeps the route from the factory's class to a Context, or says in the ledger why there is none. */
    private fun armRoute(main: Method): Route? {
        val found = runCatching { findRoute(main.declaringClass) }.getOrNull()
        if (found == null) {
            HookLog.skip("install/ChatBubbles", "no route from ${main.declaringClass.name} to a Context")
            return null
        }
        route = found
        return found
    }

    /** The chat's own shape for a side under glass; null for a centred row, a chat with none for that side or an unresolved chat. */
    internal fun glassSideOf(target: Any?, direction: Int): ChatThemes.GlassSide? {
        val side = BubbleSide.of(direction)
        // A centred row belongs to neither party, and system rows ask every frame.
        if (side == BubbleSide.CENTERED) return null
        return try {
            lookOf(target)?.glassSide(side == BubbleSide.OUTGOING)
        } catch (t: Throwable) {
            if (!sideFailedOnce) {
                sideFailedOnce = true
                HookLog.fail("chat/glassBubbles", t)
            }
            null
        }
    }

    /** True when the chat of this call has its own shape for the side, so it pads for that and the main look's inset stands down. */
    internal fun ownsSide(target: Any?, direction: Int): Boolean = glassSideOf(target, direction) != null

    /** True while the hooks can find a bubble's chat: a route is armed, and it has reached an Activity or not yet missed one. */
    internal fun reachesOwner(): Boolean = route != null && (ownerSeen || !ownerMissed)

    /** True when the chat [v] sits in has a shape glass really draws and the glass hook can reach its owner, so the media frame leaves its rows to WhatsApp. */
    internal fun shapesGlass(v: View): Boolean = reachesOwner() && ChatThemes.of(v)?.drawsPack == true

    /** Loads a themed chat's packs, and what glass makes of them, off the UI thread, so its first rows decode nothing. */
    internal fun prewarm(look: ChatThemes.Look) {
        if (route == null || (look.styleIn == 0 && look.styleOut == 0)) return
        if (!look.prewarmed.compareAndSet(false, true)) return
        try {
            packWorker.execute {
                try {
                    for (outgoing in booleanArrayOf(false, true)) {
                        val style = look.style(outgoing)
                        if (style == 0) continue
                        BubbleShapes.prewarmChat(style, if (outgoing) 3 else 2)
                        if (glassArmed) look.glassSide(outgoing)
                    }
                } catch (t: Throwable) {
                    prewarmFailed(t)
                }
            }
        } catch (t: Throwable) {
            prewarmFailed(t)
        }
    }

    /** A head start only: the first row loads whatever is missing, so one failure in the ledger is enough. */
    private fun prewarmFailed(t: Throwable) {
        if (prewarmFailedOnce) return
        prewarmFailedOnce = true
        HookLog.fail("chat/packPrewarm", t)
    }

    /** A row view answers with its own Context; a provider through the field whose type holds one Context; else null. */
    private fun findRoute(cls: Class<*>): Route? {
        if (View::class.java.isAssignableFrom(cls)) return Route(null, null, "${cls.name} is a row view")
        contextFields(cls).singleOrNull()?.let { return Route(null, it, "${cls.name}.${it.name}") }
        val holders = cls.declaredFields.filter { f ->
            !Modifier.isStatic(f.modifiers) && !f.type.isPrimitive && !f.type.isArray && !f.type.isInterface &&
                !isFramework(f.type) && contextFields(f.type).size == 1
        }
        val holder = holders.singleOrNull() ?: return null
        val context = contextFields(holder.type).single()
        holder.isAccessible = true
        return Route(holder, context, "${cls.name}.${holder.name} then ${holder.type.name}.${context.name}")
    }

    private fun contextFields(cls: Class<*>): List<Field> =
        runCatching {
            cls.declaredFields.filter { !Modifier.isStatic(it.modifiers) && Context::class.java.isAssignableFrom(it.type) }
                .onEach { it.isAccessible = true }
        }.getOrDefault(emptyList())

    private fun isFramework(cls: Class<*>): Boolean = cls.name.startsWith("java.") || cls.name.startsWith("android.") || cls.name.startsWith("kotlin.")

    /** The look of the chat this call belongs to, or null when the theme is none or any step on the way is unresolved. */
    private fun lookOf(target: Any?): ChatThemes.Look? {
        val r = route ?: return null
        val context = (if (target == null) null else r.contextOf(target)) ?: return null
        val activity = ChatThemes.activityOf(context)
        if (activity == null) {
            if (!ownerMissed) {
                ownerMissed = true
                HookLog.skip("chat/bubbleOwner", "${context.javaClass.name} reaches no Activity")
            }
            return null
        }
        if (!ownerSeen) {
            ownerSeen = true
            HookLog.hit("chat/bubbleOwner", "${context.javaClass.name} on ${activity.javaClass.simpleName}")
        }
        return ChatThemes.lookOf(activity)
    }

    /** A bubble that fails keeps the factory's own result; the first failure is the one worth reading. */
    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            if (!failedOnce) {
                failedOnce = true
                HookLog.fail("chat/bubbles", t)
            }
        }
    }

    private fun hookDrawable(method: Method, directionArg: Int, shapes: Boolean) {
        XposedBridge.hookMethod(method, object : XC_MethodHook(AFTER_MAIN_HOOKS) {
            override fun afterHookedMethod(param: MethodHookParam) {
                guarded { restyle(param, directionArg, shapes) }
            }
        })
    }

    private fun restyle(param: XC_MethodHook.MethodHookParam, directionArg: Int, shapes: Boolean) {
        val dir = param.args.getOrNull(directionArg) as? Int ?: return
        val side = BubbleSide.of(dir)
        // A centred row belongs to neither party; system rows ask every frame, so they are answered first.
        if (side == BubbleSide.CENTERED) return
        val look = lookOf(param.thisObject) ?: return
        if (!look.drawsBubbles) return
        val outgoing = side == BubbleSide.OUTGOING
        val source = param.result as? Drawable ?: return

        // Every row gets the same instance per slot from WhatsApp, so the chat's copy is made once per slot.
        val slot = if (shapes) slotOf(param.args, outgoing) else -1
        if (slot >= 0) {
            val made = look.made.get(slot)
            if (made != null && made.source === source) {
                param.result = made.copy
                return
            }
        }
        val own = make(look, param, dir, outgoing, shapes, source) ?: return
        if (slot >= 0) look.made.set(slot, ChatThemes.Made(source, own))
        param.result = own
    }

    /** The factory's arguments as one slot number, or -1 when they lie outside what WhatsApp is known to pass. */
    private fun slotOf(args: Array<out Any?>, outgoing: Boolean): Int {
        val collapse = args.getOrNull(1) as? Int ?: return -1
        if (collapse < -1 || collapse > 3 || args.size > 5) return -1
        var slot = (if (outgoing) 5 else 0) + collapse + 1
        for (i in 2 until args.size) {
            val flag = args[i] as? Boolean ?: return -1
            slot = slot * 2 + (if (flag) 1 else 0)
        }
        return slot
    }

    /** The chat's own drawable for this call, or null when its theme leaves the factory's result alone. */
    private fun make(
        look: ChatThemes.Look,
        param: XC_MethodHook.MethodHookParam,
        dir: Int,
        outgoing: Boolean,
        shapes: Boolean,
        source: Drawable,
    ): Drawable? {
        // The theme's own shape, when this side has one: the pack's art for the tail or tail-less variant asked for.
        val style = if (shapes && look.styled) look.style(outgoing) else 0
        if (style != 0) {
            // Argument 1 is WhatsApp's collapse state; 2 and 3 are the tail-less continuations.
            val collapse = param.args.getOrNull(1) as? Int ?: -1
            val shaped = BubbleShapes.chatShaped(style, dir, collapse == 2 || collapse == 3, look.bg(outgoing))
            if (shaped != null) {
                HookLog.hit("chat/bubbles", "shape")
                return shaped
            }
        }
        if (!look.colours) return null

        // The theme's colour on a copy. A mask the main look shapes keeps its own tint rule; colour art takes none.
        val own = GradientBubble.unwrap(source).constantState?.newDrawable()?.mutate() ?: return null
        val kind = if (shapes) BubbleShapes.mainKind(dir) else BubbleShapes.GlassKind.NONE
        own.colorFilter = when (kind) {
            BubbleShapes.GlassKind.ART -> null
            BubbleShapes.GlassKind.MASK -> look.bgFilter(outgoing) ?: BubbleShapes.maskFilter(dir)
            BubbleShapes.GlassKind.NONE -> look.bgFilter(outgoing)
        }
        HookLog.hit("chat/bubbles", "colour")
        return own
    }

    /** The text inset of the chat's own pack, which WhatsApp would otherwise size to the main look's. */
    private fun hookInset(method: Method, underGlass: Boolean) {
        XposedBridge.hookMethod(method, object : XC_MethodHook(AFTER_MAIN_HOOKS) {
            override fun afterHookedMethod(param: MethodHookParam) {
                guarded {
                    val dir = param.args.getOrNull(0) as? Int ?: return
                    val side = BubbleSide.of(dir)
                    if (side == BubbleSide.CENTERED) return
                    val look = lookOf(param.thisObject) ?: return
                    if (!look.styled) return
                    val outgoing = side == BubbleSide.OUTGOING
                    val style = look.style(outgoing)
                    if (style == 0) return
                    // A pack glass does not draw leaves WhatsApp's own inset.
                    if (underGlass && look.glassSide(outgoing)?.kind == BubbleShapes.GlassKind.NONE) return
                    val pad = BubbleShapes.chatInset(style, dir) ?: return
                    param.result = Rect(pad)
                }
            }
        })
    }
}
