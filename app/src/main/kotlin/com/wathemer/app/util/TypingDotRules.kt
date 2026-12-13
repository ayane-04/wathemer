// What the chat's typing dots are drawn in: WhatsApp's own grey until a Text colour is set, then that colour.
package com.wathemer.app.util

object TypingDotRules {

    /** The getter WhatsApp's typing view keeps its name for; it hands the dots their tint. */
    const val GETTER = "getTypingIndicatorDefaultColor"

    /** The typing animation's view; among the classes with that getter only the chat's typing view holds one. */
    const val LOTTIE = "com.airbnb.lottie.LottieAnimationView"

    /** The grey WhatsApp tints the typing dots with by day. */
    const val GREY_DAY = 0xFF757778.toInt()

    /** The same grey at night. */
    const val GREY_NIGHT = 0xFF959393.toInt()

    /** The clear tint WhatsApp gives its wave animation, which leaves the dots in the file's own grey. */
    const val CLEAR = 0

    /** The recording dots' grey at night, a Text seed by day as well, so the colour engine turns it into the Text colour in either mode. */
    const val RECORDING = 0xFF8D9599.toInt()

    /** Whether a class with the getter is the chat's typing view, read from the types of the fields it declares. */
    fun isTypingView(fieldTypes: List<String>): Boolean = LOTTIE in fieldTypes

    /** The dots' colour for WhatsApp's [stock] answer, where [text] is what the colour engine makes of [RECORDING]; [stock] without a Text colour or for any other colour. */
    fun colour(stock: Int, text: Int): Int =
        if (text != RECORDING && (stock == GREY_DAY || stock == GREY_NIGHT || stock == CLEAR)) text else stock
}
