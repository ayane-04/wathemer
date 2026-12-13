// WhatsApp's photo viewers: see-through windows whose black is the photo's stage, and the flags that pick how their photo flies in.
package com.wathemer.app.util

object PhotoViewers {

    /** The profile, channel and channel admin viewers share one layout; the business cover viewer is the same kind of window. */
    private val VIEWERS = setOf(
        "com.whatsapp.profile.ui.ViewProfilePhoto",
        "com.whatsapp.newsletter.profilephoto.ui.ViewNewsletterProfilePhoto",
        "com.whatsapp.conversation.ui.conversationrow.bottomsheets.newsletteradminprofilephoto.ViewNewsletterAdminProfilePhoto",
        "com.whatsapp.profile.ui.ViewCoverPhotoActivity",
    )

    /** The two an info page's photo opens: a contact's or a group's, and a channel's. */
    private val FROM_INFO = setOf(
        "com.whatsapp.profile.ui.ViewProfilePhoto",
        "com.whatsapp.newsletter.profilephoto.ui.ViewNewsletterProfilePhoto",
    )

    /** The extras a viewer reads before its window is made; the rectangle is the flight WhatsApp gives its own cover photo. */
    const val CIRCULAR = "circular_transition"
    const val RECTANGULAR = "rectangular_transition"
    const val RETURN_NAME = "circular_return_name"

    /** True for a photo viewer's window: it keeps WhatsApp's black, never a wallpaper or a card of this app's. */
    fun isViewer(cls: String?): Boolean = cls != null && cls in VIEWERS

    /** True when a launch the info page's photo was handed to may fly as a rectangle: a viewer an info page opens, with no flight name of its own. */
    fun takesRectangle(cls: String?, hasReturnName: Boolean): Boolean = cls != null && cls in FROM_INFO && !hasReturnName
}
