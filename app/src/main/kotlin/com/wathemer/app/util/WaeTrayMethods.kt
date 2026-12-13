// Which methods of WhatsApp's reactions tray the placement fix hooks, told from their shape alone.
package com.wathemer.app.util

import android.view.View
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object WaeTrayMethods {

    /** The seat-and-animate call: two ints, a boolean and a long. */
    fun seats(m: Method): Boolean {
        val p = m.parameterTypes
        return p.size == 4 && p[0] == Int::class.javaPrimitiveType && p[1] == Int::class.javaPrimitiveType &&
            p[2] == Boolean::class.javaPrimitiveType && p[3] == Long::class.javaPrimitiveType
    }

    /** The gap computation, two views and an int answering an int; public only, since a private one of that shape is also reached from layout and scroll listeners. */
    fun gaps(m: Method): Boolean {
        val p = m.parameterTypes
        return Modifier.isPublic(m.modifiers) && p.size == 3 && p[0] == View::class.java && p[1] == View::class.java &&
            p[2] == Int::class.javaPrimitiveType && m.returnType == Int::class.javaPrimitiveType
    }
}
