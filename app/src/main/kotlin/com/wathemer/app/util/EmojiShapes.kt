// The signatures of WhatsApp's emoji pieces, named as DexKit names types, so each rule can run on the desktop against both apps' real methods.
package com.wathemer.app.util

object EmojiShapes {

    /** A method as DexKit reports it: whether it is static, the type it returns and its parameter types. */
    class Sig(val isStatic: Boolean, val returns: String, val params: List<String>)

    private const val BITMAP = "android.graphics.Bitmap"
    private const val BITMAP_DRAWABLE = "android.graphics.drawable.BitmapDrawable"
    private const val RESOURCES = "android.content.res.Resources"
    private const val STRING = "java.lang.String"
    private const val CHAR_SEQUENCE = "java.lang.CharSequence"
    private const val CONTEXT = "android.content.Context"
    private const val FONT_METRICS = "android.graphics.Paint\$FontMetricsInt"
    private const val DRAWABLE = "android.graphics.drawable.Drawable"
    private const val VIEW = "android.view.View"

    /** A picture source: a picture number in, its bitmap out. */
    fun isSource(s: Sig): Boolean = !s.isStatic && s.returns == BITMAP && s.params == listOf("int")

    /** The loader's two drawable makers, one for a single picture and one for the composer: Resources first, a boolean last. */
    fun isDrawableMaker(s: Sig): Boolean =
        !s.isStatic && s.returns == BITMAP_DRAWABLE && s.params.size == 5 && s.params[0] == RESOURCES && s.params[4] == "boolean"

    /** The loader's static id lookup: the loader, a code point walker, a long and a boolean in, the id list out. */
    fun isIds(s: Sig, loader: String, idList: String): Boolean =
        s.isStatic && s.returns == idList && s.params.size == 4 && s.params[0] == loader && s.params[2] == "long" && s.params[3] == "boolean"

    /** The lookup the ids method calls: a walker and a boolean in, the long that names the picture out. */
    fun isLookup(s: Sig, walker: String): Boolean = s.isStatic && s.returns == "long" && s.params == listOf(walker, "boolean")

    /** The decoder the ids method calls: that long in, the id list out. */
    fun isDecode(s: Sig, idList: String): Boolean = s.isStatic && s.returns == idList && s.params == listOf("long")

    /** The walker's constructor, which takes the emoji's text. */
    fun isWalkerConstructor(params: List<String>): Boolean = params == listOf(CHAR_SEQUENCE)

    /** The method a single-emoji row calls on its provider: a String in, declared on the provider's own class. */
    fun isAnimated(declaring: String, s: Sig, provider: String): Boolean =
        declaring == provider && !s.isStatic && s.params == listOf(STRING)

    /** The provider's static loader, the one place an animation is made and cached: the provider, a descriptor and the emoji in, the animation out. */
    fun isLottieLoader(s: Sig, provider: String, lottie: String): Boolean =
        s.isStatic && s.returns == lottie && s.params.size == 3 && s.params[0] == provider && s.params[2] == STRING

    /** The text span's constructor: a context, the line's font metrics, the picture and the emoji's text. */
    fun isSpanConstructor(params: List<String>): Boolean = params == listOf(CONTEXT, FONT_METRICS, DRAWABLE, CHAR_SEQUENCE)

    /** The emoji panel cell's setter: the emoji's code points and its picture in, nothing out. */
    fun isCellSetter(s: Sig): Boolean = !s.isStatic && s.returns == "void" && s.params == listOf("int[]", DRAWABLE)

    /** The big emoji row's bind: one boolean in, nothing out, on the row itself. */
    fun isRowBind(s: Sig): Boolean = !s.isStatic && s.returns == "void" && s.params == listOf("boolean")

    /** The row's call once its picture shows: the picture's view and the emoji's text, with the row among them when it is static. */
    fun isRowShown(s: Sig, row: String): Boolean =
        s.returns == "void" && s.isStatic == (row in s.params) && s.params.filter { it != row } == listOf(VIEW, STRING)
}
