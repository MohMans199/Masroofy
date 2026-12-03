package dev.masroofy.core

/** قارئ JSON صغير بدون اعتماديات (Map/List/Double/String/Boolean/null) عشان النواة تفضل نقية وقابلة للاختبار. */
object MiniJson {
    fun parse(s: String): Any? { val p = P(s); val v = p.value(); p.ws(); require(p.i == s.length) { "JSON: بقايا بعد النهاية" }; return v }
    private class P(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? { ws(); require(i < s.length) { "JSON ناقص" }
            return when (val c = s[i]) {
                '{' -> obj(); '[' -> arr(); '"' -> str()
                't' -> lit("true", true); 'f' -> lit("false", false); 'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else error("JSON: رمز غير متوقع '$c' عند $i") } }
        fun lit(w: String, v: Any?): Any? { require(s.startsWith(w, i)); i += w.length; return v }
        fun num(): Double { val st = i; if (s[i] == '-') i++; while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++; return s.substring(st, i).toDouble() }
        fun str(): String { i++; val sb = StringBuilder()
            while (true) { require(i < s.length) { "JSON: نص غير مغلق" }; val c = s[i++]
                when (c) { '"' -> return sb.toString()
                    '\\' -> { when (val e = s[i++]) { 'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }; else -> sb.append(e) } }
                    else -> sb.append(c) } } }
        fun arr(): List<Any?> { i++; val out = ArrayList<Any?>(); ws(); if (s[i] == ']') { i++; return out }
            while (true) { out += value(); ws(); if (s[i] == ',') { i++; continue }; require(s[i] == ']') { "JSON: ] متوقعة" }; i++; return out } }
        fun obj(): Map<String, Any?> { i++; val out = LinkedHashMap<String, Any?>(); ws(); if (s[i] == '}') { i++; return out }
            while (true) { ws(); val k = str(); ws(); require(s[i] == ':') { "JSON: : متوقعة" }; i++; out[k] = value(); ws()
                if (s[i] == ',') { i++; continue }; require(s[i] == '}') { "JSON: } متوقعة" }; i++; return out } }
    }
}
