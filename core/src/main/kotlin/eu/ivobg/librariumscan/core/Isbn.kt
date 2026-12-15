package eu.ivobg.librariumscan.core

/** ISBN helpers. Scanners hand us EAN-13 strings; users type hyphens and spaces. */
object Isbn {
    /** Strips separators and uppercases a trailing X. Does not validate. */
    fun clean(raw: String): String =
        raw.trim().filter { it.isDigit() || it == 'X' || it == 'x' }.uppercase()

    /** Returns a valid ISBN-13 (978/979) for a valid ISBN-10 or ISBN-13, otherwise null. */
    fun toIsbn13(raw: String): String? {
        val s = clean(raw)
        return when (s.length) {
            13 -> s.takeIf { isValid13(it) && (it.startsWith("978") || it.startsWith("979")) }
            10 -> if (isValid10(s)) from10(s) else null
            else -> null
        }
    }

    fun isValid13(s: String): Boolean {
        if (s.length != 13 || !s.all { it.isDigit() }) return false
        val sum = s.take(12).mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum()
        return (10 - sum % 10) % 10 == s[12] - '0'
    }

    fun isValid10(s: String): Boolean {
        if (s.length != 10) return false
        var sum = 0
        for (i in 0 until 10) {
            val c = s[i]
            val v = when {
                c.isDigit() -> c - '0'
                c == 'X' && i == 9 -> 10
                else -> return false
            }
            sum += v * (10 - i)
        }
        return sum % 11 == 0
    }

    private fun from10(isbn10: String): String {
        val body = "978" + isbn10.take(9)
        val sum = body.mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum()
        return body + ((10 - sum % 10) % 10)
    }
}
