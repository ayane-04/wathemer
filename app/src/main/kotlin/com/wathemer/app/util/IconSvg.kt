// A small reader for the SVG an icon pack may use: shapes, plain paints, groups and transforms; it never expands entities or follows references.
package com.wathemer.app.util

import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

object IconSvg {

    /** One shape as path data. [fill] and [stroke] are ARGB with their opacity folded in, and 0 means that paint is off; [matrix] is a b c d e f or null. */
    class Shape(
        val d: String,
        val fill: Int,
        val stroke: Int,
        val strokeWidth: Float,
        val cap: Int,
        val join: Int,
        val evenOdd: Boolean,
        val matrix: FloatArray?,
    )

    /** [width] and [height] are the viewport; [incomplete] means something that changes the look was not understood, so the picture must not be drawn. */
    class Doc(val width: Float, val height: Float, val shapes: List<Shape>, val problems: List<String>, val incomplete: Boolean)

    const val CAP_BUTT = 0
    const val CAP_ROUND = 1
    const val CAP_SQUARE = 2
    const val JOIN_MITER = 0
    const val JOIN_ROUND = 1
    const val JOIN_BEVEL = 2

    private const val MAX_SHAPES = 600
    private const val MAX_TAGS = 6000
    private const val MAX_DEPTH = 32
    private const val MAX_PATH_CHARS = 64 * 1024
    private const val MAX_ATTRS = 64
    /** A transform list longer than this is never a real one, and the call pattern would rescan it. */
    private const val MAX_TRANSFORM = 400

    /** The viewport a file without one is drawn on. */
    const val DEFAULT_SIDE = 24f

    /** Reads [text]; [colour] keeps the file's own paints, else every paint becomes white with its opacity so a tint can fill it. Null when it is no SVG. */
    fun parse(text: String, colour: Boolean): Doc? = try {
        Reader(text, colour).run()
    } catch (e: Exception) {
        null
    }

    private class Style(
        val fill: Int? = OPAQUE_BLACK,
        val stroke: Int? = null,
        val strokeWidth: Float = 1f,
        val cap: Int = CAP_BUTT,
        val join: Int = JOIN_MITER,
        val evenOdd: Boolean = false,
        val fillOpacity: Float = 1f,
        val strokeOpacity: Float = 1f,
        val opacity: Float = 1f,
        val matrix: FloatArray? = null,
    ) {
        fun copy(
            fill: Int? = this.fill,
            stroke: Int? = this.stroke,
            strokeWidth: Float = this.strokeWidth,
            cap: Int = this.cap,
            join: Int = this.join,
            evenOdd: Boolean = this.evenOdd,
            fillOpacity: Float = this.fillOpacity,
            strokeOpacity: Float = this.strokeOpacity,
            opacity: Float = this.opacity,
            matrix: FloatArray? = this.matrix,
        ) = Style(fill, stroke, strokeWidth, cap, join, evenOdd, fillOpacity, strokeOpacity, opacity, matrix)
    }

    private const val OPAQUE_BLACK = 0xFF000000.toInt()

    /** A paint value: nothing, a colour, or text this reader cannot use. */
    private sealed interface Paint {
        data object Off : Paint
        data object Unusable : Paint
        class Rgb(val argb: Int) : Paint
    }

    private class Tag(val name: String, val attrs: Map<String, String>, val closing: Boolean, val selfClosing: Boolean)

    private val IDENTITY = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)

    private val NAMED = mapOf(
        "black" to 0x000000, "white" to 0xFFFFFF, "red" to 0xFF0000, "green" to 0x008000, "blue" to 0x0000FF,
        "yellow" to 0xFFFF00, "cyan" to 0x00FFFF, "aqua" to 0x00FFFF, "magenta" to 0xFF00FF, "fuchsia" to 0xFF00FF,
        "gray" to 0x808080, "grey" to 0x808080, "silver" to 0xC0C0C0, "maroon" to 0x800000, "olive" to 0x808000,
        "lime" to 0x00FF00, "teal" to 0x008080, "navy" to 0x000080, "purple" to 0x800080, "orange" to 0xFFA500,
    )

    /** Elements that change what is drawn and are not drawn here, so a file using one is refused. */
    private val HARD = setOf("use", "image", "text", "tspan", "foreignObject", "style", "switch", "script")

    private val DRAWN = setOf("path", "circle", "ellipse", "rect", "line", "polyline", "polygon")

    private val SEPARATORS = Regex("[\\s,]+")

    private val TRANSFORM_CALL = Regex("([a-zA-Z]+)\\s*\\(([^)]*)\\)")

    private class Reader(private val s: String, private val colour: Boolean) {
        private val shapes = ArrayList<Shape>()
        private val problems = LinkedHashSet<String>()
        private var incomplete = false
        private var sawRoot = false
        private var width = DEFAULT_SIDE
        private var height = DEFAULT_SIDE
        private var rootMatrix: FloatArray? = null

        fun run(): Doc? {
            val stack = ArrayList<Style>()
            var skip = 0
            var tags = 0
            var i = 0
            val n = s.length
            while (i < n) {
                val lt = s.indexOf('<', i)
                if (lt < 0) break
                i = lt + 1
                if (i >= n) break
                if (s.startsWith("!--", i)) { i = after(s.indexOf("-->", i + 3), 3); continue }
                if (s.startsWith("![CDATA[", i)) { i = after(s.indexOf("]]>", i), 3); continue }
                val c = s[i]
                if (c == '?') { i = after(s.indexOf("?>", i), 2); continue }
                if (c == '!') { i = skipDeclaration(i); continue }
                if (++tags > MAX_TAGS) return null
                val parsed = readTag(i) ?: return null
                i = parsed.second
                val tag = parsed.first
                if (tag.closing) {
                    if (skip > 0) skip-- else if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
                    continue
                }
                if (skip > 0) {
                    if (!tag.selfClosing) skip++
                    continue
                }
                if (stack.size >= MAX_DEPTH) return null
                val parent = stack.lastOrNull() ?: Style()
                when (tag.name) {
                    "svg" -> {
                        val first = !sawRoot
                        if (first) readRoot(tag)
                        var st = styleOf(parent, tag.attrs)
                        // A viewBox that does not start at the origin moves everything inside by its offset.
                        if (first) rootMatrix?.let { st = st.copy(matrix = multiply(it, st.matrix ?: IDENTITY)) }
                        if (!tag.selfClosing) stack.add(st)
                    }
                    "g" -> {
                        val st = styleOf(parent, tag.attrs)
                        if (!tag.selfClosing) stack.add(st)
                    }
                    in DRAWN -> {
                        if (!sawRoot) return null
                        val st = styleOf(parent, tag.attrs)
                        addShape(tag, st)
                        if (!tag.selfClosing) stack.add(st)
                    }
                    else -> {
                        if (tag.name in HARD) refuse("uses <${tag.name}>, which isn't drawn")
                        if (!tag.selfClosing) skip++
                    }
                }
            }
            if (!sawRoot) return null
            val w = if (width > 0f) width else DEFAULT_SIDE
            val h = if (height > 0f) height else DEFAULT_SIDE
            return Doc(w, h, shapes, problems.toList(), incomplete)
        }

        private fun after(at: Int, len: Int): Int = if (at < 0) s.length else at + len

        /** A DOCTYPE with its bracketed part, skipped whole and never read. */
        private fun skipDeclaration(from: Int): Int {
            var depth = 0
            var j = from
            while (j < s.length) {
                when (s[j]) {
                    '[' -> depth++
                    ']' -> depth--
                    '>' -> if (depth <= 0) return j + 1
                }
                j++
            }
            return s.length
        }

        /** The tag that starts after its '<' at [from], and where the next scan resumes; null for text that is no tag. */
        private fun readTag(from: Int): Pair<Tag, Int>? {
            var i = from
            val n = s.length
            val closing = s[i] == '/'
            if (closing) i++
            val nameStart = i
            while (i < n && !s[i].isWhitespace() && s[i] != '/' && s[i] != '>') i++
            if (i >= n || i == nameStart) return null
            val name = s.substring(nameStart, i).substringAfter(':')
            val attrs = LinkedHashMap<String, String>()
            var selfClosing = false
            while (i < n) {
                while (i < n && s[i].isWhitespace()) i++
                if (i >= n) return null
                if (s[i] == '>') { i++; break }
                if (s[i] == '/') {
                    selfClosing = true
                    i++
                    continue
                }
                val aStart = i
                while (i < n && s[i] != '=' && !s[i].isWhitespace() && s[i] != '/' && s[i] != '>') i++
                val aName = s.substring(aStart, i)
                while (i < n && s[i].isWhitespace()) i++
                var value = ""
                if (i < n && s[i] == '=') {
                    i++
                    while (i < n && s[i].isWhitespace()) i++
                    if (i < n && (s[i] == '"' || s[i] == '\'')) {
                        val q = s[i]
                        val end = s.indexOf(q, i + 1)
                        if (end < 0) return null
                        value = s.substring(i + 1, end)
                        i = end + 1
                    } else {
                        val vStart = i
                        while (i < n && !s[i].isWhitespace() && s[i] != '>') i++
                        value = s.substring(vStart, i)
                    }
                }
                if (aName.isNotEmpty() && attrs.size < MAX_ATTRS) attrs[aName] = decode(value)
            }
            return Tag(name, attrs, closing, selfClosing) to i
        }

        private fun decode(v: String): String {
            if (v.indexOf('&') < 0) return v
            return v.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
        }

        private fun refuse(why: String) {
            incomplete = true
            problems += why
        }

        private fun readRoot(tag: Tag) {
            sawRoot = true
            val box = numbers(tag.attrs["viewBox"])
            if (box != null && box.size == 4 && box[2] > 0f && box[3] > 0f) {
                width = box[2]
                height = box[3]
                if (box[0] != 0f || box[1] != 0f) rootMatrix = floatArrayOf(1f, 0f, 0f, 1f, -box[0], -box[1])
            } else {
                width = length(tag.attrs["width"]) ?: DEFAULT_SIDE
                height = length(tag.attrs["height"]) ?: DEFAULT_SIDE
            }
        }

        private fun styleOf(parent: Style, attrs: Map<String, String>): Style {
            var st = parent
            for ((k, v) in attrs) st = applyProperty(st, k, v)
            attrs["style"]?.let { css ->
                for (decl in css.split(';')) {
                    val at = decl.indexOf(':')
                    if (at > 0) st = applyProperty(st, decl.substring(0, at).trim(), decl.substring(at + 1).trim())
                }
            }
            attrs["transform"]?.let { raw ->
                val t = transformOf(raw)
                if (t == null) refuse("has a transform this version can't read") else st = st.copy(matrix = multiply(st.matrix ?: IDENTITY, t))
            }
            return st
        }

        private fun applyProperty(st: Style, name: String, value: String): Style = when (name) {
            "fill" -> when (val p = paint(value)) {
                is Paint.Off -> st.copy(fill = null)
                is Paint.Rgb -> st.copy(fill = p.argb)
                is Paint.Unusable -> {
                    if (value.trim().startsWith("url(")) refuse("paints with a gradient or pattern")
                    st
                }
            }
            "stroke" -> when (val p = paint(value)) {
                is Paint.Off -> st.copy(stroke = null)
                is Paint.Rgb -> st.copy(stroke = p.argb)
                is Paint.Unusable -> {
                    if (value.trim().startsWith("url(")) refuse("strokes with a gradient or pattern")
                    st
                }
            }
            "stroke-width" -> length(value)?.takeIf { it >= 0f }?.let { st.copy(strokeWidth = it) } ?: st
            "stroke-linecap" -> when (value.trim()) {
                "butt" -> st.copy(cap = CAP_BUTT)
                "round" -> st.copy(cap = CAP_ROUND)
                "square" -> st.copy(cap = CAP_SQUARE)
                else -> st
            }
            "stroke-linejoin" -> when (value.trim()) {
                "miter", "miter-clip", "arcs" -> st.copy(join = JOIN_MITER)
                "round" -> st.copy(join = JOIN_ROUND)
                "bevel" -> st.copy(join = JOIN_BEVEL)
                else -> st
            }
            "fill-rule" -> when (value.trim()) {
                "evenodd" -> st.copy(evenOdd = true)
                "nonzero" -> st.copy(evenOdd = false)
                else -> st
            }
            "fill-opacity" -> fraction(value)?.let { st.copy(fillOpacity = it) } ?: st
            "stroke-opacity" -> fraction(value)?.let { st.copy(strokeOpacity = it) } ?: st
            // Group opacity is folded into each shape's own, which is exact for shapes that do not overlap.
            "opacity" -> fraction(value)?.let { st.copy(opacity = st.opacity * it) } ?: st
            "stroke-dasharray" -> {
                if (value.trim() != "none" && value.isNotBlank()) refuse("draws dashes, which isn't supported")
                st
            }
            "clip-path", "mask", "filter" -> {
                if (value.trim() != "none" && value.isNotBlank()) refuse("uses $name, which isn't supported")
                st
            }
            else -> st
        }

        private fun paint(raw: String): Paint {
            val v = raw.trim()
            if (v.isEmpty()) return Paint.Unusable
            val lower = v.lowercase(Locale.ROOT)
            return when {
                lower == "none" || lower == "transparent" -> Paint.Off
                lower == "currentcolor" -> Paint.Rgb(if (colour) OPAQUE_BLACK else 0xFFFFFFFF.toInt())
                lower.startsWith("#") -> hex(lower.substring(1))?.let { Paint.Rgb(it) } ?: Paint.Unusable
                lower.startsWith("rgb") -> rgbFunction(lower)?.let { Paint.Rgb(it) } ?: Paint.Unusable
                NAMED.containsKey(lower) -> Paint.Rgb(0xFF000000.toInt() or NAMED.getValue(lower))
                else -> Paint.Unusable
            }
        }

        private fun hex(h: String): Int? {
            if (h.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
            return when (h.length) {
                3 -> expand(h[0], h[1], h[2], 'f')
                4 -> expand(h[0], h[1], h[2], h[3])
                6 -> (0xFF shl 24) or h.toInt(16)
                8 -> {
                    val rgb = h.substring(0, 6).toInt(16)
                    val a = h.substring(6, 8).toInt(16)
                    (a shl 24) or rgb
                }
                else -> null
            }
        }

        private fun expand(r: Char, g: Char, b: Char, a: Char): Int {
            fun d(c: Char) = "$c$c".toInt(16)
            return (d(a) shl 24) or (d(r) shl 16) or (d(g) shl 8) or d(b)
        }

        private fun rgbFunction(v: String): Int? {
            val inner = v.substringAfter('(', "").substringBefore(')', "")
            if (inner.isEmpty()) return null
            val parts = inner.split(',', ' ', '/').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size != 3 && parts.size != 4) return null
            fun channel(p: String): Int? {
                val f = if (p.endsWith("%")) p.dropLast(1).toFloatOrNull()?.let { it * 2.55f } else p.toFloatOrNull()
                return f?.roundToInt()?.coerceIn(0, 255)
            }
            val r = channel(parts[0]) ?: return null
            val g = channel(parts[1]) ?: return null
            val b = channel(parts[2]) ?: return null
            val a = if (parts.size == 4) fraction(parts[3]) ?: return null else 1f
            return ((a * 255f).roundToInt().coerceIn(0, 255) shl 24) or (r shl 16) or (g shl 8) or b
        }

        /** 0 to 1, or a percentage of it. */
        private fun fraction(raw: String): Float? {
            val v = raw.trim()
            val f = if (v.endsWith("%")) v.dropLast(1).toFloatOrNull()?.div(100f) else v.toFloatOrNull()
            return f?.takeIf { !it.isNaN() }?.coerceIn(0f, 1f)
        }

        private fun length(raw: String?): Float? {
            val v = raw?.trim() ?: return null
            val f = (if (v.endsWith("px")) v.dropLast(2) else v).toFloatOrNull() ?: return null
            return f.takeIf { !it.isNaN() && !it.isInfinite() }
        }

        private fun numbers(raw: String?): FloatArray? {
            val v = raw?.trim() ?: return null
            if (v.isEmpty()) return null
            val parts = v.split(SEPARATORS).filter { it.isNotEmpty() }
            val out = FloatArray(parts.size)
            for (k in parts.indices) {
                val f = parts[k].toFloatOrNull() ?: return null
                if (f.isNaN() || f.isInfinite()) return null
                out[k] = f
            }
            return out
        }

        private fun transformOf(raw: String): FloatArray? {
            if (raw.length > MAX_TRANSFORM) return null
            var m = IDENTITY
            var at = 0
            while (true) {
                val found = TRANSFORM_CALL.find(raw, at) ?: break
                // Only separators may lie between two calls, or the text holds something this reader does not know.
                if (raw.substring(at, found.range.first).any { !it.isWhitespace() && it != ',' }) return null
                val a = numbers(found.groupValues[2]) ?: if (found.groupValues[2].isBlank()) FloatArray(0) else return null
                val t = when (found.groupValues[1]) {
                    "matrix" -> if (a.size == 6) a.copyOf() else return null
                    "translate" -> when (a.size) {
                        1 -> floatArrayOf(1f, 0f, 0f, 1f, a[0], 0f)
                        2 -> floatArrayOf(1f, 0f, 0f, 1f, a[0], a[1])
                        else -> return null
                    }
                    "scale" -> when (a.size) {
                        1 -> floatArrayOf(a[0], 0f, 0f, a[0], 0f, 0f)
                        2 -> floatArrayOf(a[0], 0f, 0f, a[1], 0f, 0f)
                        else -> return null
                    }
                    "rotate" -> when (a.size) {
                        1 -> rotation(a[0])
                        3 -> multiply(multiply(floatArrayOf(1f, 0f, 0f, 1f, a[1], a[2]), rotation(a[0])), floatArrayOf(1f, 0f, 0f, 1f, -a[1], -a[2]))
                        else -> return null
                    }
                    "skewX" -> if (a.size == 1) floatArrayOf(1f, 0f, tan(Math.toRadians(a[0].toDouble())).toFloat(), 1f, 0f, 0f) else return null
                    "skewY" -> if (a.size == 1) floatArrayOf(1f, tan(Math.toRadians(a[0].toDouble())).toFloat(), 0f, 1f, 0f, 0f) else return null
                    else -> return null
                }
                m = multiply(m, t)
                at = found.range.last + 1
            }
            if (raw.substring(at).any { !it.isWhitespace() && it != ',' }) return null
            return m
        }

        private fun rotation(deg: Float): FloatArray {
            val r = Math.toRadians(deg.toDouble())
            val c = cos(r).toFloat()
            val sn = sin(r).toFloat()
            return floatArrayOf(c, sn, -sn, c, 0f, 0f)
        }

        private fun addShape(tag: Tag, st: Style) {
            if (shapes.size >= MAX_SHAPES) {
                refuse("has more shapes than this version draws")
                return
            }
            val d = pathData(tag) ?: return
            val fill = paintOf(st.fill, st.fillOpacity * st.opacity)
            val strokeOn = st.strokeWidth > 0f
            val stroke = if (strokeOn) paintOf(st.stroke, st.strokeOpacity * st.opacity) else 0
            if (fill == 0 && stroke == 0) return
            val m = st.matrix?.takeIf { !it.contentEquals(IDENTITY) }
            shapes += Shape(d, fill, stroke, st.strokeWidth, st.cap, st.join, st.evenOdd, m?.copyOf())
        }

        /** [argb] with [opacity] folded into its alpha, as a white of that alpha for a template; 0 when nothing would show. */
        private fun paintOf(argb: Int?, opacity: Float): Int {
            if (argb == null) return 0
            val a = ((argb ushr 24) * opacity).roundToInt().coerceIn(0, 255)
            if (a == 0) return 0
            val rgb = if (colour) argb and 0xFFFFFF else 0xFFFFFF
            return (a shl 24) or rgb
        }

        /** The shape's outline as path data. A shape that draws nothing (no size, no points) is skipped; one with a value that cannot be read marks the file incomplete. */
        private fun pathData(tag: Tag): String? {
            val a = tag.attrs
            var unreadable = false
            fun num(key: String, default: Float = 0f): Float? {
                if (!a.containsKey(key)) return default
                val v = length(a[key])
                if (v == null) unreadable = true
                return v
            }
            val data: String? = when (tag.name) {
                "path" -> {
                    val d = a["d"]?.trim()
                    if (d != null && d.length > MAX_PATH_CHARS) unreadable = true
                    d?.takeIf { it.isNotEmpty() && it.length <= MAX_PATH_CHARS }
                }
                "circle" -> {
                    val cx = num("cx"); val cy = num("cy"); val r = num("r")
                    if (cx == null || cy == null || r == null || r <= 0f) null else ellipse(cx, cy, r, r)
                }
                "ellipse" -> {
                    val cx = num("cx"); val cy = num("cy"); val rx = num("rx"); val ry = num("ry")
                    if (cx == null || cy == null || rx == null || ry == null || rx <= 0f || ry <= 0f) null else ellipse(cx, cy, rx, ry)
                }
                "rect" -> {
                    val x = num("x"); val y = num("y"); val w = num("width"); val h = num("height")
                    var rx = num("rx", -1f); var ry = num("ry", -1f)
                    if (x == null || y == null || w == null || h == null || w <= 0f || h <= 0f || rx == null || ry == null) {
                        null
                    } else {
                        if (rx < 0f) rx = if (ry >= 0f) ry else 0f
                        if (ry < 0f) ry = rx
                        rect(x, y, w, h, min(rx, w / 2f), min(ry, h / 2f))
                    }
                }
                "line" -> {
                    val x1 = num("x1"); val y1 = num("y1"); val x2 = num("x2"); val y2 = num("y2")
                    if (x1 == null || y1 == null || x2 == null || y2 == null) null else "M${f(x1)} ${f(y1)}L${f(x2)} ${f(y2)}"
                }
                "polyline", "polygon" -> {
                    val raw = a["points"]
                    val pts = if (raw == null) null else numbers(raw)
                    if (raw != null && pts == null) unreadable = true
                    if (pts == null || pts.size < 4) {
                        null
                    } else {
                        val sb = StringBuilder()
                        var k = 0
                        while (k + 1 < pts.size) {
                            sb.append(if (k == 0) 'M' else 'L').append(f(pts[k])).append(' ').append(f(pts[k + 1]))
                            k += 2
                        }
                        if (tag.name == "polygon") sb.append('Z')
                        sb.toString()
                    }
                }
                else -> null
            }
            if (unreadable) refuse("has a <${tag.name}> that can't be read")
            return data
        }

        private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float): String =
            "M${f(cx - rx)} ${f(cy)}A${f(rx)} ${f(ry)} 0 1 0 ${f(cx + rx)} ${f(cy)}A${f(rx)} ${f(ry)} 0 1 0 ${f(cx - rx)} ${f(cy)}Z"

        private fun rect(x: Float, y: Float, w: Float, h: Float, rx: Float, ry: Float): String {
            if (rx <= 0f || ry <= 0f) return "M${f(x)} ${f(y)}H${f(x + w)}V${f(y + h)}H${f(x)}Z"
            return "M${f(x + rx)} ${f(y)}H${f(x + w - rx)}A${f(rx)} ${f(ry)} 0 0 1 ${f(x + w)} ${f(y + ry)}" +
                "V${f(y + h - ry)}A${f(rx)} ${f(ry)} 0 0 1 ${f(x + w - rx)} ${f(y + h)}" +
                "H${f(x + rx)}A${f(rx)} ${f(ry)} 0 0 1 ${f(x)} ${f(y + h - ry)}" +
                "V${f(y + ry)}A${f(rx)} ${f(ry)} 0 0 1 ${f(x + rx)} ${f(y)}Z"
        }

        /** A coordinate with no exponent, which a path reader may not take. */
        private fun f(v: Float): String {
            if (v == v.roundToInt().toFloat() && abs(v) < 1e7f) return v.roundToInt().toString()
            return String.format(Locale.ROOT, "%.4f", v).trimEnd('0').trimEnd('.')
        }
    }

    /** [a] then [b]: the matrix that applies [b] first, both as a b c d e f. */
    fun multiply(a: FloatArray, b: FloatArray): FloatArray = floatArrayOf(
        a[0] * b[0] + a[2] * b[1],
        a[1] * b[0] + a[3] * b[1],
        a[0] * b[2] + a[2] * b[3],
        a[1] * b[2] + a[3] * b[3],
        a[0] * b[4] + a[2] * b[5] + a[4],
        a[1] * b[4] + a[3] * b[5] + a[5],
    )
}
