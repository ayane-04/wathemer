// Telling WhatsApp's own classes by name, for the ones a build moves to another package without renaming them.
package com.wathemer.app.util

internal object WaClassNames {

    /** The chat's message list; its package changes between builds and its name does not. */
    const val CONVERSATION_LIST = "ConversationListViewImpl"

    /** True when [name] is the class [simple] in any package; a name that only ends in the same letters is another class. */
    fun isNamed(name: String, simple: String): Boolean {
        val cut = name.length - simple.length
        return cut >= 0 && name.endsWith(simple) && (cut == 0 || name[cut - 1] == '.')
    }
}
