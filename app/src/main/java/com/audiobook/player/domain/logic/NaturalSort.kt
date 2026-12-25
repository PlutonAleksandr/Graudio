package com.audiobook.player.domain.logic

/**
 * Pure Kotlin, thread-safe natural comparator supporting Cyrillic (with correct ё/Ё ordering),
 * Latin, arbitrarily large ASCII decimal numbers, and hierarchical paths.
 */
class NaturalSort {

    fun compare(first: String, second: String): Int {
        if (first == second) return 0
        val primary = compareNatural(first, second)
        return if (primary != 0) primary else first.compareTo(second)
    }

    fun comparePaths(firstPath: String, secondPath: String): Int {
        if (firstPath == secondPath) return 0
        val firstSegments = splitPath(firstPath)
        val secondSegments = splitPath(secondPath)
        val sharedCount = minOf(firstSegments.size, secondSegments.size)
        for (i in 0 until sharedCount) {
            val primary = compareNatural(firstSegments[i], secondSegments[i])
            if (primary != 0) return primary
        }
        val sizeComparison = firstSegments.size.compareTo(secondSegments.size)
        if (sizeComparison != 0) return sizeComparison
        for (i in 0 until sharedCount) {
            val rawComparison = firstSegments[i].compareTo(secondSegments[i])
            if (rawComparison != 0) return rawComparison
        }
        return firstPath.compareTo(secondPath)
    }

    fun comparator(): Comparator<String> = Comparator(::compare)

    fun pathComparator(): Comparator<String> = Comparator(::comparePaths)

    fun sort(items: List<String>): List<String> = items.sortedWith(comparator())

    fun sortPaths(paths: List<String>): List<String> = paths.sortedWith(pathComparator())

    private fun splitPath(path: String): List<String> =
        path.replace('\\', '/')
            .split('/')
            .filter { it.isNotEmpty() }

    private fun compareNatural(first: String, second: String): Int {
        var i = 0
        var j = 0
        while (i < first.length && j < second.length) {
            val firstIsDigit = first[i].isAsciiDigit()
            val secondIsDigit = second[j].isAsciiDigit()

            if (firstIsDigit && secondIsDigit) {
                val firstEnd = findDigitChunkEnd(first, i)
                val secondEnd = findDigitChunkEnd(second, j)
                val numericComparison = compareDigitChunks(first, i, firstEnd, second, j, secondEnd)
                if (numericComparison != 0) return numericComparison
                i = firstEnd
                j = secondEnd
            } else if (!firstIsDigit && !secondIsDigit) {
                val charComparison = charSortKey(first[i]).compareTo(charSortKey(second[j]))
                if (charComparison != 0) return charComparison
                i++
                j++
            } else {
                val charComparison = charSortKey(first[i]).compareTo(charSortKey(second[j]))
                return if (charComparison != 0) charComparison else first[i].compareTo(second[j])
            }
        }
        return first.length.compareTo(second.length)
    }

    private fun findDigitChunkEnd(text: String, start: Int): Int {
        var index = start
        while (index < text.length && text[index].isAsciiDigit()) {
            index++
        }
        return index
    }

    private fun compareDigitChunks(
        first: String,
        firstStart: Int,
        firstEnd: Int,
        second: String,
        secondStart: Int,
        secondEnd: Int,
    ): Int {
        var f = firstStart
        while (f < firstEnd && first[f] == '0') f++
        var s = secondStart
        while (s < secondEnd && second[s] == '0') s++

        val firstSignificantLength = firstEnd - f
        val secondSignificantLength = secondEnd - s
        if (firstSignificantLength != secondSignificantLength) {
            return firstSignificantLength.compareTo(secondSignificantLength)
        }

        for (offset in 0 until firstSignificantLength) {
            val digitComparison = first[f + offset].compareTo(second[s + offset])
            if (digitComparison != 0) return digitComparison
        }
        return 0
    }

    private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

    /**
     * Maps every Unicode character to an integer key with Russian 'ё'/'Ё' placed
     * immediately after 'е' and before 'ж', while preserving case-insensitive ordering.
     */
    private fun charSortKey(ch: Char): Int {
        val lower = ch.lowercaseChar()
        return if (lower == 'ё') {
            ('е'.code shl 1) + 1
        } else {
            lower.code shl 1
        }
    }
}
