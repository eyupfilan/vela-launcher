package com.eyupfilan.velalauncher.data

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Turkish-aware text folding, A-Z bucketing, fuzzy scoring, and a zero-dependency
 * safe recursive-descent arithmetic evaluator for Spotlight.
 */
object TurkishIndex {

    val TR_LOCALE: Locale = Locale("tr", "TR")

    val ALPHABET: List<String> = listOf(
        "A", "B", "C", "Ç", "D", "E", "F", "G", "H", "I", "İ",
        "J", "K", "L", "M", "N", "O", "Ö", "P", "R", "S", "Ş",
        "T", "U", "Ü", "V", "W", "X", "Y", "Z", "#"
    )

    fun fold(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(
                when (ch) {
                    'Ç', 'ç' -> 'c'
                    'Ğ', 'ğ' -> 'g'
                    'İ', 'I', 'ı', 'i' -> 'i'
                    'Ö', 'ö' -> 'o'
                    'Ş', 'ş' -> 's'
                    'Ü', 'ü' -> 'u'
                    else -> ch.lowercaseChar()
                }
            )
        }
        return sb.toString()
    }

    fun bucketFor(label: String): String {
        val first = label.trimStart().firstOrNull() ?: return "#"
        val upper = when (first) {
            'i', 'İ' -> "İ"
            'ı', 'I' -> "I"
            'ç', 'Ç' -> "Ç"
            'ğ', 'Ğ' -> "G"
            'ö', 'Ö' -> "Ö"
            'ş', 'Ş' -> "Ş"
            'ü', 'Ü' -> "Ü"
            else -> first.uppercaseChar().toString()
        }
        return if (upper in ALPHABET) upper else "#"
    }

    /**
     * Returns match score (> 0 means matched, higher is better), or -1 if no match.
     */
    fun matchScore(foldedQuery: String, foldedLabel: String): Int {
        if (foldedQuery.isEmpty()) return 1
        if (foldedLabel == foldedQuery) return 100
        if (foldedLabel.startsWith(foldedQuery)) return 80
        val wordIdx = foldedLabel.indexOf(" $foldedQuery")
        if (wordIdx >= 0) return 65
        val containsIdx = foldedLabel.indexOf(foldedQuery)
        if (containsIdx >= 0) return (45 - containsIdx).coerceAtLeast(25)

        // Subsequence fuzzy match (e.g. "wtsp" -> "whatsapp")
        var qi = 0
        var consecutive = 0
        var score = 0
        for (ch in foldedLabel) {
            if (qi < foldedQuery.length && ch == foldedQuery[qi]) {
                qi++
                consecutive++
                score += consecutive * 2
            } else {
                consecutive = 0
            }
        }
        return if (qi == foldedQuery.length) score.coerceAtLeast(5) else -1
    }

    /**
     * Evaluates safe arithmetic like "24*15", "(10+5)/3", "2,5*4".
     * Returns formatted Turkish result string or null if not a math expression.
     */
    fun evaluateMath(raw: String): String? {
        val expr = raw.trim()
            .replace(',', '.')
            .replace('×', '*')
            .replace('x', '*')
            .replace('÷', '/')
            .replace(" ", "")

        if (expr.length < 3) return null
        if (!expr.any { it == '+' || it == '-' || it == '*' || it == '/' || it == '%' }) return null
        if (expr.any { !it.isDigit() && it !in "+-*/.%()" }) return null

        return try {
            val result = Parser(expr).parse()
            if (result.isNaN() || result.isInfinite()) return null
            val symbols = DecimalFormatSymbols(TR_LOCALE)
            if (result == result.toLong().toDouble() && kotlin.math.abs(result) < 1e15) {
                DecimalFormat("#,###", symbols).format(result.toLong())
            } else {
                DecimalFormat("#,###.####", symbols).format(result)
            }
        } catch (_: Exception) {
            null
        }
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun parse(): Double {
            val v = parseExpression()
            if (pos != s.length) throw IllegalArgumentException("Unexpected char")
            return v
        }

        private fun parseExpression(): Double {
            var v = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> { pos++; v += parseTerm() }
                    '-' -> { pos++; v -= parseTerm() }
                    else -> return v
                }
            }
            return v
        }

        private fun parseTerm(): Double {
            var v = parseFactor()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> { pos++; v *= parseFactor() }
                    '/' -> { pos++; val d = parseFactor(); if (d == 0.0) throw ArithmeticException(); v /= d }
                    '%' -> { pos++; val d = parseFactor(); if (d == 0.0) throw ArithmeticException(); v %= d }
                    else -> return v
                }
            }
            return v
        }

        private fun parseFactor(): Double {
            if (pos >= s.length) throw IllegalArgumentException("EOF")
            if (s[pos] == '+') { pos++; return parseFactor() }
            if (s[pos] == '-') { pos++; return -parseFactor() }
            if (s[pos] == '(') {
                pos++
                val v = parseExpression()
                if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("Unclosed )")
                pos++
                return v
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            if (start == pos) throw IllegalArgumentException("No number")
            return s.substring(start, pos).toDouble()
        }
    }
}
