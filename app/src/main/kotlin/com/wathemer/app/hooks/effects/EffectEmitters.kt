// How each particle effect is laid out: where its particles start, how they move and when they live. Sizes are in dp, times in ms.
package com.wathemer.app.hooks.effects

import java.util.Random
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

internal object EffectEmitters {

    private const val TAU = 6.2831855f

    /** Particles an effect of [count] needs room for. */
    fun capacity(kind: Fx, count: Int): Int = when (kind) {
        Fx.FIREWORKS -> count * 84 + 1
        Fx.POWDER -> count * 48
        Fx.EMBERS -> count + 15
        else -> count
    }

    fun fill(kind: Fx, v: ParticleView, w: Int, h: Int, count: Int) {
        val d = v.resources.displayMetrics.density
        val rnd = Random(System.nanoTime())
        when (kind) {
            Fx.BALLOONS -> balloons(v, w, h, count, d, rnd)
            Fx.FIREWORKS -> fireworks(v, w, h, count, d, rnd)
            Fx.EMBERS -> embers(v, w, h, count, d, rnd)
            Fx.COINS -> coins(v, w, h, count, d, rnd)
            Fx.LAUGH -> laugh(v, w, h, count, d, rnd)
            Fx.POWDER -> powder(v, w, h, count, d, rnd)
            Fx.FLAKES -> flakes(v, w, h, count, d, rnd)
            Fx.GLINTS -> glints(v, w, h, count, d, rnd)
            Fx.GLOW_WARM -> glowWarm(v, w, h)
            Fx.SPARKS_GOLD -> sparksGold(v, w, h, count, d, rnd)
        }
    }

    private fun Random.range(a: Float, b: Float) = a + (b - a) * nextFloat()

    private fun Random.sign(a: Float, b: Float) = range(a, b) * (if (nextBoolean()) 1f else -1f)

    /** Milliseconds until a particle that starts at [p0] with [v0], [a] and [k] has passed [target] going the way of [a]. */
    private fun reach(p0: Float, v0: Float, a: Float, k: Float, target: Float): Float {
        var ms = 0f
        while (ms < 9_000f) {
            val p = motion(p0, v0, a, k, ms / 1000f)
            if ((a > 0f && p >= target) || (a < 0f && p <= target)) return ms
            ms += 20f
        }
        return ms
    }

    // ── Birthday ──

    /** Balloons let go below the screen, each lifting off slowly, then rising at its own pace and leaning as it sways. */
    private fun balloons(v: ParticleView, w: Int, h: Int, n: Int, d: Float, rnd: Random) {
        val sw = v.spriteWidth(0)
        val sh = v.spriteHeight(0)
        val knot = v.spritePivotY(0)
        val columns = (0 until n).shuffled(rnd)
        val colours = (0 until 7).shuffled(rnd)
        val depths = FloatArray(n) { 0.66f + 0.5f * rnd.nextFloat() }
        // Far balloons first, so the near ones overlap them.
        for (i in (0 until n).sortedBy { depths[it] }) {
            val sc = 84f * d * depths[i] / sw
            val toTop = sh * sc * knot
            val toEnd = sh * sc * (1f - knot)
            val x = w * (0.06f + 0.88f * (columns[i] + 0.5f) / n) + (rnd.nextFloat() - 0.5f) * w * 0.05f
            val vt = h * rnd.range(0.388f, 0.576f)
            val k = 1.5f
            val y0 = h + toTop + 4f * d
            v.add(
                sprite = colours[i % colours.size], delayMs = rnd.nextFloat() * 700f,
                lifeMs = (y0 + toEnd) / vt * 1000f + 1000f / k + 80f,
                x = x, y = y0, ay = -vt * k, drag = k, lean = -rnd.range(5f, 9f),
                s0 = sc, s1 = sc, fadeIn = 0.04f,
                swayA = rnd.range(9f, 23f) * d, swayF = rnd.range(1.3f, 2.3f), swayP = rnd.nextFloat() * TAU,
            )
        }
    }

    // ── New year ──

    /** Rockets climb on a trail, flash and open into a ring of sparks, under a dimmed screen. */
    private fun fireworks(v: ParticleView, w: Int, h: Int, n: Int, d: Float, rnd: Random) {
        val times = floatArrayOf(160f, 760f, 1360f, 1960f)
        val fx = floatArrayOf(0.28f, 0.74f, 0.50f, 0.22f)
        val fy = floatArrayOf(0.30f, 0.24f, 0.40f, 0.50f)
        val order = (0 until 5).shuffled(rnd)
        val dim = max(w, h) * 1.1f / v.spriteWidth(7)
        v.add(sprite = 7, delayMs = 0f, lifeMs = 4_300f, x = w / 2f, y = h / 2f, s0 = dim, s1 = dim, alpha = 0.5f, fadeIn = 0.14f, fadeOut = 0.28f)
        val head = 14f * d / v.spriteWidth(5)
        val rise = 520f
        val k = 2.2f
        for (b in 0 until minOf(n, times.size)) {
            val colour = order[b % 5]
            val bx = w * (fx[b] + (rnd.nextFloat() - 0.5f) * 0.08f)
            val by = h * (fy[b] + (rnd.nextFloat() - 0.5f) * 0.06f)
            val t = times[b]
            val climb = -(h - by) * k / (1f - kotlin.math.exp(-k * rise / 1000f))
            v.add(sprite = 5, delayMs = t, lifeMs = rise, x = bx, y = h.toFloat(), vy = climb, drag = k, s0 = head, s1 = head, fadeIn = 0.05f, fadeOut = 0.12f, trail = 8)
            val flash = 150f * d / v.spriteWidth(6)
            v.add(sprite = 6, delayMs = t + rise, lifeMs = 380f, x = bx, y = by, s0 = flash * 0.2f, s1 = flash, alpha = 0.85f, fadeIn = 0.08f, fadeOut = 0.85f)
            val spark = 1f / v.spriteWidth(0)
            for (j in 0 until 64) {
                val ang = j / 64f * TAU + rnd.range(-0.08f, 0.08f)
                val sp = rnd.range(280f, 600f) * d
                val size = rnd.range(12f, 18f) * d * spark
                v.add(
                    sprite = if (rnd.nextFloat() < 0.18f) 5 else colour, delayMs = t + rise + rnd.range(0f, 40f), lifeMs = rnd.range(1050f, 1700f),
                    x = bx, y = by, vx = cos(ang) * sp, vy = sin(ang) * sp, ay = 150f * d, drag = 2.3f,
                    s0 = size, s1 = size * 0.4f, fadeIn = 0.02f, fadeOut = 0.5f,
                    swayP = rnd.nextFloat() * TAU, flags = ParticleView.TWINKLE, trail = 4,
                )
            }
            for (j in 0 until 16) {
                val ang = rnd.nextFloat() * TAU
                val sp = rnd.range(40f, 150f) * d
                val size = rnd.range(7f, 10f) * d * spark
                v.add(
                    sprite = colour, delayMs = t + rise + rnd.range(120f, 420f), lifeMs = rnd.range(900f, 1500f),
                    x = bx, y = by, vx = cos(ang) * sp, vy = sin(ang) * sp, ay = 90f * d, drag = 1.6f,
                    s0 = size, s1 = size * 0.5f, fadeIn = 0.05f, fadeOut = 0.5f, swayP = rnd.nextFloat() * TAU, flags = ParticleView.TWINKLE,
                )
            }
        }
    }

    // ── Fire ──

    /** A warm glow along the bottom edge, patches of heat that swell and die, and embers that lift, drift and cool. */
    private fun embers(v: ParticleView, w: Int, h: Int, n: Int, d: Float, rnd: Random) {
        val glow = w * 1.9f / v.spriteWidth(3)
        v.add(sprite = 3, delayMs = 0f, lifeMs = 3_300f, x = w / 2f, y = h.toFloat(), s0 = glow, s1 = glow, alpha = 0.5f, fadeIn = 0.25f, fadeOut = 0.5f)
        for (i in 0 until 14) {
            val s = w * rnd.range(0.4f, 0.7f) / v.spriteWidth(3)
            v.add(
                sprite = 3, delayMs = rnd.range(0f, 1_800f), lifeMs = rnd.range(900f, 1_500f),
                x = w * (0.06f + 0.88f * i / 13f) + rnd.range(-0.04f, 0.04f) * w, y = h + 8f * d, vy = -rnd.range(30f, 80f) * d,
                s1 = s, alpha = 0.42f, flags = ParticleView.PULSE,
            )
        }
        for (i in 0 until n) {
            val heat = rnd.nextFloat()
            val sprite = if (heat < 0.30f) 0 else if (heat < 0.75f) 1 else 2
            val s = rnd.range(7f, 20f) * d / v.spriteWidth(sprite)
            v.add(
                sprite = sprite, delayMs = rnd.range(0f, 1_500f), lifeMs = rnd.range(1_400f, 2_400f),
                x = rnd.nextFloat() * w, y = h + 14f * d, vx = rnd.range(-30f, 30f) * d, vy = -rnd.range(170f, 420f) * d,
                ay = -rnd.range(15f, 50f) * d, drag = rnd.range(0.35f, 0.7f),
                s0 = s, s1 = s * 0.3f, fadeIn = 0.08f, fadeOut = 0.55f,
                swayA = rnd.range(10f, 32f) * d, swayF = rnd.range(2.2f, 4.6f), swayP = rnd.nextFloat() * TAU, flags = ParticleView.TWINKLE, trail = 2,
            )
        }
    }

    // ── Money ──

    /** Coins that spin edge on and flash, and banknotes that flutter, all falling to a terminal speed. */
    private fun coins(v: ParticleView, w: Int, h: Int, n: Int, d: Float, rnd: Random) {
        for (i in 0 until n) {
            val bill = i % 5 >= 3
            val sprite = if (bill) 1 else 0
            val size = (if (bill) rnd.range(84f, 124f) else rnd.range(38f, 64f)) * d
            val s = size / v.spriteWidth(sprite)
            val vt = h * rnd.range(0.46f, 0.62f)
            val k = 1.8f
            val y0 = -size * 0.7f - rnd.nextFloat() * h * 0.1f
            val v0 = rnd.range(40f, 120f) * d
            v.add(
                sprite = sprite, delayMs = rnd.range(0f, 1_100f), lifeMs = reach(y0, v0, vt * k, k, h + size * 0.7f) + 80f,
                x = rnd.nextFloat() * w, y = y0, vy = v0, ay = vt * k, drag = k,
                rot = rnd.range(-20f, 20f), spin = rnd.sign(if (bill) 25f else 40f, if (bill) 70f else 140f),
                s0 = s, s1 = s, fadeIn = 0.03f,
                swayA = (if (bill) rnd.range(14f, 34f) else rnd.range(6f, 16f)) * d, swayF = rnd.range(1.4f, 2.8f), swayP = rnd.nextFloat() * TAU,
                flipF = if (bill) rnd.range(1.6f, 3.4f) else rnd.range(5f, 10f), flipP = rnd.nextFloat() * TAU,
            )
        }
    }

    // ── Laugh ──

    /** Big emoji dropped from above the screen, tumbling a little as they fall. */
    private fun laugh(v: ParticleView, w: Int, h: Int, n: Int, d: Float, rnd: Random) {
        for (i in 0 until n) {
            val size = rnd.range(56f, 120f) * d
            val s = size / v.spriteWidth(0)
            val y0 = -size * 0.7f
            val v0 = rnd.range(0f, 140f) * d
            val g = rnd.range(780f, 1100f) * d
            val k = 0.28f
            v.add(
                sprite = 0, delayMs = rnd.range(0f, 1_700f), lifeMs = reach(y0, v0, g, k, h + size * 0.7f) + 80f,
                x = rnd.range(0.05f, 0.95f) * w, y = y0, vy = v0, ay = g, drag = k,
                rot = rnd.range(-25f, 25f), spin = rnd.sign(40f, 160f), s0 = s * 0.92f, s1 = s, fadeIn = 0.03f,
                swayA = rnd.range(8f, 22f) * d, swayF = rnd.range(1.4f, 3f), swayP = rnd.nextFloat() * TAU,
            )
        }
    }

    // ── Holi ──

    /** Powder thrown from a few points: heavy puffs that swell as they slow, and grains that outrun them. */
    private fun powder(v: ParticleView, w: Int, h: Int, n: Int, d: Float, rnd: Random) {
        val times = floatArrayOf(0f, 420f, 900f, 1400f)
        val fx = floatArrayOf(0.24f, 0.78f, 0.50f, 0.50f)
        val fy = floatArrayOf(0.56f, 0.46f, 0.66f, 0.34f)
        val order = (0 until 5).shuffled(rnd)
        val puff = v.spriteWidth(0)
        for (b in 0 until minOf(n, times.size)) {
            val colour = order[b % 5]
            val bx = w * fx[b]
            val by = h * fy[b]
            for (j in 0 until 12) {
                val ang = rnd.nextFloat() * TAU
                val sp = rnd.range(60f, 380f) * d * (0.4f + 0.6f * rnd.nextFloat())
                val size = rnd.range(90f, 170f) * d
                v.add(
                    sprite = colour, delayMs = times[b] + rnd.range(0f, 60f), lifeMs = rnd.range(1_700f, 2_500f),
                    x = bx, y = by, vx = cos(ang) * sp, vy = sin(ang) * sp - 20f * d, ay = -30f * d, drag = 3.2f,
                    rot = rnd.range(-180f, 180f), spin = rnd.range(-25f, 25f),
                    s0 = 0.3f * size / puff, s1 = 1.1f * size / puff, alpha = 0.72f, fadeIn = 0.06f, fadeOut = 0.62f,
                )
            }
            for (j in 0 until 36) {
                val ang = rnd.nextFloat() * TAU
                val sp = rnd.range(180f, 560f) * d
                val s = rnd.range(5f, 11f) * d / v.spriteWidth(5)
                v.add(
                    sprite = 5 + colour, delayMs = times[b] + rnd.range(0f, 80f), lifeMs = rnd.range(1_300f, 2_200f),
                    x = bx, y = by, vx = cos(ang) * sp, vy = sin(ang) * sp, ay = 60f * d, drag = 2.4f,
                    s0 = s, s1 = s * 0.7f, alpha = 0.9f, fadeIn = 0.04f, fadeOut = 0.6f,
                )
            }
        }
    }

    // ── Christmas ──

    /** Two waves of Snowfall's own flakes dropped hard, near ones crystals that turn, far ones soft dots. */
    private fun flakes(v: ParticleView, w: Int, h: Int, n: Int, d: Float, rnd: Random) {
        for (i in 0 until n) {
            val depth = 0.45f + 0.95f * rnd.nextFloat()
            val crystal = depth > 0.9f
            val sprite = if (crystal) 1 + rnd.nextInt(2) else 0
            val size = (if (crystal) 14f + 16f * (depth - 0.9f) / 0.5f else 5f + 8f * (depth - 0.45f) / 0.45f) * d
            val s = size / v.spriteWidth(sprite)
            val y0 = -size - rnd.nextFloat() * h * 0.08f
            val v0 = (h - y0 + size) / (rnd.range(1.5f, 2.4f) / (0.8f + 0.3f * depth))
            val wave = if (i < n * 0.6f) rnd.range(0f, 700f) else rnd.range(700f, 1_500f)
            v.add(
                sprite = sprite, delayMs = wave, lifeMs = reach(y0, v0, 40f * d, 0.2f, h + size) + 80f,
                x = rnd.nextFloat() * w, y = y0, vy = v0, ay = 40f * d, drag = 0.2f,
                rot = rnd.range(0f, 360f), spin = if (crystal) rnd.sign(20f, 70f) else 0f,
                s0 = s, s1 = s, alpha = 0.6f + 0.4f * depth, fadeIn = 0.05f,
                swayA = rnd.range(8f, 26f) * d, swayF = rnd.range(1.4f, 3.2f), swayP = rnd.nextFloat() * TAU,
            )
        }
    }

    // ── Sparkles ──

    /** Four-pointed glints that bloom and fade in place across the chat. */
    private fun glints(v: ParticleView, w: Int, h: Int, n: Int, d: Float, rnd: Random) {
        for (i in 0 until n) {
            val big = rnd.nextFloat() < 0.5f
            val sprite = if (big) 0 else if (rnd.nextFloat() < 0.6f) 1 else 2
            val size = (if (big) rnd.range(28f, 70f) else rnd.range(10f, 24f)) * d
            v.add(
                sprite = sprite, delayMs = rnd.range(0f, 2_100f), lifeMs = rnd.range(900f, 1_500f),
                x = rnd.range(0.06f, 0.94f) * w, y = rnd.range(0.12f, 0.88f) * h, vy = -rnd.range(8f, 26f) * d,
                rot = rnd.range(-15f, 15f), spin = rnd.range(-30f, 30f),
                s1 = size / v.spriteWidth(sprite), fadeIn = 0.25f, fadeOut = 0.45f, flags = ParticleView.PULSE or ParticleView.TWINKLE,
                swayP = rnd.nextFloat() * TAU,
            )
        }
    }

    // ── Diwali ──

    /** An amber glow breathing in along the bottom edge. */
    private fun glowWarm(v: ParticleView, w: Int, h: Int) {
        val s = w * 1.9f / v.spriteWidth(0)
        v.add(sprite = 0, delayMs = 0f, lifeMs = 3_300f, x = w / 2f, y = h.toFloat(), s0 = s, s1 = s, alpha = 0.34f, fadeIn = 0.3f, fadeOut = 0.5f)
    }

    /** Gold motes lifting from the lower half of the screen and flickering as they go. */
    private fun sparksGold(v: ParticleView, w: Int, h: Int, n: Int, d: Float, rnd: Random) {
        for (i in 0 until n) {
            val star = rnd.nextFloat() < 0.3f
            val sprite = if (star) 1 else 0
            val s = (if (star) rnd.range(10f, 18f) else rnd.range(6f, 14f)) * d / v.spriteWidth(sprite)
            v.add(
                sprite = sprite, delayMs = rnd.range(0f, 1_100f), lifeMs = rnd.range(1_400f, 2_150f),
                x = rnd.nextFloat() * w, y = h * rnd.range(0.7f, 1f), vx = rnd.range(-20f, 20f) * d, vy = -rnd.range(50f, 160f) * d, drag = 0.4f,
                rot = rnd.range(-20f, 20f), spin = rnd.range(-40f, 40f), s0 = s, s1 = s * 0.5f, fadeIn = 0.15f, fadeOut = 0.5f,
                swayA = rnd.range(6f, 20f) * d, swayF = rnd.range(1.6f, 3.4f), swayP = rnd.nextFloat() * TAU, flags = ParticleView.TWINKLE,
            )
        }
    }
}
