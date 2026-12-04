// Every message effect as data: its words and emoji, its limits, and the layers it plays. Add one by adding an Effect.
package com.wathemer.app.hooks.effects

/** The code-drawn particle systems; each has an emitter in EffectEmitters. */
internal enum class Fx { BALLOONS, FIREWORKS, EMBERS, COINS, LAUGH, POWDER, FLAKES, GLINTS, GLOW_WARM, SPARKS_GOLD }

/** Where a Lottie sits on the stage: width as a fraction of the stage, the composition's height over width, and the centre. */
internal class Place(
    val width: Float = 1f,
    val aspect: Float = 1f,
    val cx: Float = 0.5f,
    val cy: Float = -1f,
    val bottom: Float = 0f,
    val fill: Boolean = false,
)

/** A change made to WhatsApp's own file before it is played: none, its slate grey turned gold, its green like-button heart dropped, or its green hearts turned red. */
internal enum class Tweak { NONE, GOLD, NO_BUTTON, RED }

/** One layer of an effect, alive from [startMs] to [endMs] on the effect's clock. */
internal sealed class Layer(val startMs: Long, val endMs: Long)

/** WhatsApp's own Lottie by raw name; the layer is skipped where the build has no such raw. */
internal class LottieLayer(
    val raw: String,
    startMs: Long,
    endMs: Long,
    val place: Place,
    val mirror: Boolean = false,
    val pop: Boolean = false,
    val repeats: Int = 0,
    val tweak: Tweak = Tweak.NONE,
) : Layer(startMs, endMs)

/** A code-drawn particle system of [count] particles. */
internal class ParticleLayer(val kind: Fx, startMs: Long, endMs: Long, val count: Int) : Layer(startMs, endMs)

/** Where a phrase may sit: anywhere in a message, only in a short one, or as the whole message, stretched or repeated. */
internal enum class Fit { ANYWHERE, SHORT, WHOLE }

/** An occasion effect is limited per day and an everyday one per hour; [fit] says how much of a message its phrases must be. */
internal class Effect(
    val id: String,
    val occasion: Boolean,
    val phrases: List<String>,
    val emoji: List<Int>,
    val layers: List<Layer>,
    val fit: Fit = Fit.ANYWHERE,
) {
    val durationMs: Long = layers.maxOf { it.endMs }
}

internal object EffectRegistry {

    private const val HEARTS = "like_received_animation"
    private const val CONFETTI = "wds_ic_nye_2026_status_interactions_confetti"
    private const val CAKE = "birthday_cake"
    private const val DIWALI = "wds_ic_anim_status_hearts_send_gradient_diwali"
    private const val SPARKLE = "white_sparkle_anim"
    private const val GOAL = "worldcup_2026_status_like_fx"
    private const val WAVE = "waving_hand_voice_chat_lottie"

    private fun hearts(start: Long, width: Float, cx: Float, mirror: Boolean) =
        LottieLayer(HEARTS, start, start + 2_100, Place(width, 1000f / 720f, cx, bottom = 0.07f), mirror, tweak = Tweak.RED)

    private fun diwaliHeart(start: Long, cx: Float, bottom: Float) =
        LottieLayer(DIWALI, start, start + 1_150, Place(0.58f, 2f, cx, bottom = bottom), tweak = Tweak.NO_BUTTON)

    private fun sparkle(start: Long, cx: Float, cy: Float, width: Float) =
        LottieLayer(SPARKLE, start, start + 2_400, Place(width, 1f, cx, cy), pop = true, tweak = Tweak.GOLD)

    /** The heart family, any of them alone or up to three together: the red heart and its suit, the coloured hearts, and the decorated ones. */
    private val HEART_EMOJI = listOf(
        0x2764, 0x2665,
        0x1F9E1, 0x1F49B, 0x1F49A, 0x1F499, 0x1F49C, 0x1F5A4, 0x1F90D, 0x1F90E, 0x1FA77, 0x1FA75, 0x1FA76,
        0x1F495, 0x1F496, 0x1F497, 0x1F498, 0x1F49D, 0x1F49E, 0x1F493, 0x2763, 0x1F49F,
    )

    /** Order is priority: the first effect whose phrase is in a message plays, so the more specific occasion goes first. */
    val all: List<Effect> = listOf(
        Effect(
            "birthday", occasion = true,
            phrases = listOf(
                "happy birthday", "happy bday", "hbd", "feliz cumpleaños", "feliz cumple", "feliz aniversário",
                "joyeux anniversaire", "alles gute zum geburtstag", "buon compleanno",
            ),
            emoji = listOf(0x1F382, 0x1F973),
            layers = listOf(
                ParticleLayer(Fx.BALLOONS, 0, 4_400, 11),
                LottieLayer(CAKE, 500, 3_100, Place(0.60f, 1f, 0.5f, 0.55f), pop = true),
            ),
        ),
        Effect(
            "diwali", occasion = true,
            phrases = listOf("happy diwali", "happy deepavali", "shubh diwali", "shubh deepavali"),
            emoji = listOf(0x1FA94),
            layers = listOf(
                ParticleLayer(Fx.GLOW_WARM, 0, 3_400, 1),
                diwaliHeart(0, 0.24f, 0.10f), diwaliHeart(300, 0.76f, 0.12f), diwaliHeart(600, 0.50f, 0.16f),
                diwaliHeart(950, 0.32f, 0.22f), diwaliHeart(1_250, 0.68f, 0.24f),
                ParticleLayer(Fx.SPARKS_GOLD, 150, 3_400, 28),
            ),
        ),
        Effect(
            "holi", occasion = true,
            phrases = listOf("happy holi"),
            emoji = emptyList(),
            layers = listOf(ParticleLayer(Fx.POWDER, 0, 3_950, 4)),
        ),
        Effect(
            "christmas", occasion = true,
            phrases = listOf("merry christmas", "feliz navidad", "joyeux noël", "joyeux noel", "frohe weihnachten", "buon natale", "feliz natal"),
            emoji = listOf(0x1F384),
            layers = listOf(ParticleLayer(Fx.FLAKES, 0, 4_400, 120)),
        ),
        Effect(
            "fireworks", occasion = true,
            phrases = listOf("happy new year", "feliz año nuevo", "feliz ano novo", "bonne année", "frohes neues jahr", "felice anno nuovo", "buon anno"),
            emoji = listOf(0x1F386, 0x1F387),
            layers = listOf(ParticleLayer(Fx.FIREWORKS, 0, 4_400, 4)),
        ),
        Effect(
            "confetti", occasion = true,
            phrases = listOf(
                "congrats", "congratulations", "congratulation", "felicidades", "felicitaciones", "parabéns", "parabens",
                "félicitations", "felicitations", "glückwunsch", "glueckwunsch", "gluckwunsch", "congratulazioni",
            ),
            emoji = listOf(0x1F389, 0x1F38A),
            layers = listOf(
                LottieLayer(CONFETTI, 0, 2_800, Place(fill = true)),
                LottieLayer(CONFETTI, 260, 3_050, Place(fill = true), mirror = true),
            ),
        ),
        Effect(
            "goal", occasion = true,
            phrases = listOf("goal"),
            fit = Fit.WHOLE,
            emoji = listOf(0x26BD),
            layers = listOf(
                LottieLayer(GOAL, 0, 1_750, Place(fill = true)),
                LottieLayer(GOAL, 280, 2_030, Place(fill = true), mirror = true),
                LottieLayer(GOAL, 560, 2_310, Place(fill = true)),
            ),
        ),
        Effect(
            "sparkles", occasion = false,
            phrases = listOf("well done", "proud of you"),
            fit = Fit.SHORT,
            emoji = listOf(0x2728),
            layers = listOf(
                ParticleLayer(Fx.GLINTS, 0, 3_600, 46),
                sparkle(0, 0.26f, 0.32f, 0.26f), sparkle(320, 0.76f, 0.24f, 0.22f), sparkle(640, 0.50f, 0.46f, 0.30f),
                sparkle(960, 0.22f, 0.64f, 0.20f), sparkle(1_280, 0.78f, 0.58f, 0.24f),
            ),
        ),
        Effect(
            "hearts", occasion = false,
            phrases = listOf("love you", "te amo", "te quiero", "eu te amo", "je t'aime", "ich liebe dich", "ti amo"),
            fit = Fit.SHORT,
            emoji = HEART_EMOJI,
            layers = listOf(hearts(0, 1.15f, 0.50f, false), hearts(220, 0.95f, 0.22f, true), hearts(420, 0.95f, 0.78f, false), hearts(640, 1.30f, 0.50f, true)),
        ),
        Effect(
            "money", occasion = false,
            phrases = listOf("payday"),
            fit = Fit.SHORT,
            emoji = listOf(0x1F4B8, 0x1F4B0),
            layers = listOf(ParticleLayer(Fx.COINS, 0, 4_450, 30)),
        ),
        Effect(
            "laugh", occasion = false,
            phrases = emptyList(),
            emoji = listOf(0x1F602, 0x1F923),
            layers = listOf(ParticleLayer(Fx.LAUGH, 0, 3_800, 20)),
        ),
        Effect(
            "fire", occasion = false,
            phrases = emptyList(),
            emoji = listOf(0x1F525),
            layers = listOf(ParticleLayer(Fx.EMBERS, 0, 3_900, 96)),
        ),
        Effect(
            "wave", occasion = false,
            phrases = emptyList(),
            emoji = listOf(0x1F44B),
            layers = listOf(LottieLayer(WAVE, 0, 3_000, Place(0.60f, 1f, 0.5f, 0.46f), pop = true, repeats = 1)),
        ),
    )
}
