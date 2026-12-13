// The Chats options with Liquid Glass off, in numbers: the cards row's card, and where the toolbar's inset goes under a strip.
package com.wathemer.app.util

object ChatsPlain {

    /** By night a card lifts whatever it sits on, page or wallpaper; its white is off every seed, so no theme recolours it. */
    const val CARD_NIGHT = 0x1AFEFEFE

    /** By day the same step goes darker; its black is off every seed too. */
    const val CARD_DAY = 0x0F000001

    fun card(night: Boolean): Int = if (night) CARD_NIGHT else CARD_DAY

    /** The list's top inset that moves onto the container when a strip goes above the list, as WhatsApp moves it for its own; 0 moves nothing. */
    fun insetToMove(listTop: Int, containerTop: Int): Int = if (listTop > 0 && containerTop == 0) listTop else 0
}
