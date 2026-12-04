// A map that holds its keys weakly, for facts about framework objects that come and go.
package com.wathemer.app.util

import java.util.WeakHashMap

/** Keys compare as in a [WeakHashMap], by equals and hashCode: identity for a class that overrides neither, a Theme's styles for a theme. One lock. */
class WeakKeyMap<V : Any> {

    private val map = WeakHashMap<Any, V>()

    fun get(key: Any): V? = synchronized(map) { map[key] }

    fun put(key: Any, value: V) {
        synchronized(map) { map[key] = value }
    }

    /** The value for [key], made by [make] outside the lock when there is none; two threads may both make one and the first kept wins. */
    fun getOrPut(key: Any, make: () -> V): V {
        get(key)?.let { return it }
        val made = make()
        synchronized(map) { return map.getOrPut(key) { made } }
    }

    val size: Int get() = synchronized(map) { map.size }
}
