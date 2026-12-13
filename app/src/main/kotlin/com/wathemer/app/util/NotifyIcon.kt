// What the notification icon setting means: the stored choice, and which small icon of WhatsApp's counts as its logo.
package com.wathemer.app.util

object NotifyIcon {

    /** WhatsApp's logo as a small icon, found by this resource name because its id moves with every build. */
    const val LOGO_ENTRY = "notifybar"

    /** Asks the card to show the small icon, not the launcher icon; a phone that does not know it ignores it. */
    const val EXTRA_PREFER_SMALL_ICON = "android.app.preferSmallIcon"

    /** The stored choice for a picture the user made; an empty choice is WhatsApp's own. */
    const val CHOICE_OWN = "own"

    /** The stored choice for a built-in shape starts with this, then the shape's id. */
    const val SHAPE_PREFIX = "b:"

    enum class Kind { STOCK, OWN, SHAPE }

    fun kindOf(stored: String?): Kind = when {
        stored.isNullOrEmpty() -> Kind.STOCK
        stored == CHOICE_OWN -> Kind.OWN
        stored.startsWith(SHAPE_PREFIX) && stored.length > SHAPE_PREFIX.length -> Kind.SHAPE
        else -> Kind.STOCK
    }

    fun shapeChoice(id: String): String = SHAPE_PREFIX + id

    /** The shape id inside a stored choice; null when the choice is not a shape. */
    fun shapeId(stored: String?): String? = stored?.takeIf { kindOf(it) == Kind.SHAPE }?.substring(SHAPE_PREFIX.length)

    /** True only for a resource icon of the host's own package named [LOGO_ENTRY], so WaEnhancer's picture icon and every other small icon keep what they are. */
    fun isLogo(resPackage: String?, hostPackage: String, type: String?, entry: String?): Boolean =
        resPackage == hostPackage && entry == LOGO_ENTRY && (type == "drawable" || type == "mipmap")
}
