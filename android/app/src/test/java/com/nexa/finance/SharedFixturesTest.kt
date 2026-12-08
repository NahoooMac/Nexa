package com.nexa.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The same real-message cases the iPhone tests use (fixtures/sms-cases.json), so both apps read banks alike. */
class SharedFixturesTest {
    @Test fun androidMatchesSharedCases() {
        val file = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "fixtures/sms-cases.json") }.first { it.exists() }
        @Suppress("UNCHECKED_CAST") val cases = Json(file.readText()).parse() as List<Map<String, Any?>>
        assertTrue(cases.size >= 7)
        for (c in cases) {
            val name = c["name"] as String
            val p = SmsParser.parse(c["sender"] as String, c["body"] as String)
            val kind = c["kind"] as String?
            if (kind == null) { assertNull(name, p); continue }
            p!!
            assertEquals(name, kind, p.kind.name)
            assertEquals(name, (c["amount"] as Number).toLong(), p.amount)
            (c["fee"] as Number?)?.let { assertEquals(name, it.toLong(), p.fee) }
            (c["vat"] as Number?)?.let { assertEquals(name, it.toLong(), p.vat) }
            (c["balance"] as Number?)?.let { assertEquals(name, it.toLong(), p.balance) }
            (c["reference"] as String?)?.let { assertEquals(name, it, p.reference) }
            (c["counterparty"] as String?)?.let { assertEquals(name, it, p.counterparty) }
            (c["category"] as String?)?.let { assertEquals(name, it, p.category) }
            (c["account"] as String?)?.let { assertEquals(name, it, p.account.filter(Char::isDigit)) }
        }
    }

    /** Tiny JSON reader for the fixture file (objects, arrays, strings, numbers, null). */
    private class Json(val s: String) {
        var i = 0
        fun parse(): Any? { ws(); return when (s[i]) {
            '{' -> { i++; val m = LinkedHashMap<String, Any?>(); ws(); if (s[i] == '}') { i++; return m }
                while (true) { ws(); val k = str(); ws(); i++; m[k] = parse(); ws(); if (s[i++] == '}') return m } ; @Suppress("UNREACHABLE_CODE") m }
            '[' -> { i++; val l = ArrayList<Any?>(); ws(); if (s[i] == ']') { i++; return l }
                while (true) { l += parse(); ws(); if (s[i++] == ']') return l }; @Suppress("UNREACHABLE_CODE") l }
            '"' -> str()
            'n' -> { i += 4; null }
            't' -> { i += 4; true }
            'f' -> { i += 5; false }
            else -> { val st = i; while (i < s.length && s[i] in "-+.eE0123456789") i++; s.substring(st, i).toDouble() }
        } }
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun str(): String { i++; val b = StringBuilder()
            while (s[i] != '"') { if (s[i] == '\\') { i++; when (s[i]) { 'n' -> b.append('\n'); 'u' -> { b.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }; else -> b.append(s[i]) } } else b.append(s[i]); i++ }
            i++; return b.toString() }
    }
}
