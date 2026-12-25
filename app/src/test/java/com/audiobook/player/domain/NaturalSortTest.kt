package com.audiobook.player.domain

import com.audiobook.player.domain.logic.NaturalSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalSortTest {

    private val naturalSort = NaturalSort()

    @Test
    fun sortsCyrillicChaptersNaturally() {
        val input = listOf(
            "Глава 10.mp3",
            "Глава 2.mp3",
            "Глава 100.mp3",
            "Глава 1.mp3",
            "Глава 12.mp3",
            "Глава 3.mp3",
        )
        val expected = listOf(
            "Глава 1.mp3",
            "Глава 2.mp3",
            "Глава 3.mp3",
            "Глава 10.mp3",
            "Глава 12.mp3",
            "Глава 100.mp3",
        )
        assertEquals(expected, naturalSort.sort(input))
    }

    @Test
    fun sortsLatinFilesWithLeadingZerosAndMixedWidths() {
        val input = listOf(
            "2_chapter.mp3",
            "10_outro.mp3",
            "01_intro.mp3",
            "003_part.mp3",
        )
        val expected = listOf(
            "01_intro.mp3",
            "2_chapter.mp3",
            "003_part.mp3",
            "10_outro.mp3",
        )
        assertEquals(expected, naturalSort.sort(input))
    }

    @Test
    fun sortsCyrillicCaseInsensitivelyAndPlacesYoAfterYe() {
        val input = listOf(
            "яблоко",
            "Жук",
            "Ёлка",
            "еж",
            "Ель",
            "арбуз",
            "ёж",
            "белка",
        )
        val expected = listOf(
            "арбуз",
            "белка",
            "еж",
            "Ель",
            "ёж",
            "Ёлка",
            "Жук",
            "яблоко",
        )
        assertEquals(expected, naturalSort.sort(input))
    }

    @Test
    fun sortsVolumesAndChaptersByPathSegments() {
        val input = listOf(
            "Том 10/Глава 1.mp3",
            "Том 2/Глава 10.mp3",
            "Том 1/Глава 10.mp3",
            "Том 2/Глава 1.mp3",
            "Том 1/Глава 2.mp3",
            "Том 2/Глава 2.mp3",
        )
        val expected = listOf(
            "Том 1/Глава 2.mp3",
            "Том 1/Глава 10.mp3",
            "Том 2/Глава 1.mp3",
            "Том 2/Глава 2.mp3",
            "Том 2/Глава 10.mp3",
            "Том 10/Глава 1.mp3",
        )
        assertEquals(expected, naturalSort.sortPaths(input))
    }

    @Test
    fun doesNotSortSiblingVolumeWithDashBeforeShorterVolume() {
        val input = listOf(
            "Том 1 - Бонус/Глава 1.mp3",
            "Том 1/Глава 10.mp3",
            "Том 1/Глава 2.mp3",
            "Том 2/Глава 1.mp3",
        )
        val expected = listOf(
            "Том 1/Глава 2.mp3",
            "Том 1/Глава 10.mp3",
            "Том 1 - Бонус/Глава 1.mp3",
            "Том 2/Глава 1.mp3",
        )
        assertEquals(expected, naturalSort.sortPaths(input))
    }

    @Test
    fun normalizesBackslashesAndDuplicateSlashes() {
        val input = listOf(
            "Том 2\\Глава 1.mp3",
            "Том 1//Глава 10.mp3",
            "/Том 1/Глава 2.mp3",
        )
        val expected = listOf(
            "/Том 1/Глава 2.mp3",
            "Том 1//Глава 10.mp3",
            "Том 2\\Глава 1.mp3",
        )
        assertEquals(expected, naturalSort.sortPaths(input))
    }

    @Test
    fun handlesFourLevelNestedPaths() {
        val input = listOf(
            "Цикл 1/Книга 10/Том 1/Глава 1.mp3",
            "Цикл 1/Книга 2/Том 2/Глава 1.mp3",
            "Цикл 1/Книга 2/Том 1/Глава 10.mp3",
            "Цикл 1/Книга 2/Том 1/Глава 2.mp3",
        )
        val expected = listOf(
            "Цикл 1/Книга 2/Том 1/Глава 2.mp3",
            "Цикл 1/Книга 2/Том 1/Глава 10.mp3",
            "Цикл 1/Книга 2/Том 2/Глава 1.mp3",
            "Цикл 1/Книга 10/Том 1/Глава 1.mp3",
        )
        assertEquals(expected, naturalSort.sortPaths(input))
    }

    @Test
    fun handlesLeadingZerosTieBreakingDeterministically() {
        assertTrue(naturalSort.compare("chapter 1a", "chapter 01b") < 0)
        assertEquals(0, naturalSort.compare("Глава 02", "Глава 02"))
        val zeros = listOf("1", "001", "01")
        assertEquals(listOf("1", "01", "001"), naturalSort.sort(zeros))

        val allZeros = listOf("000", "0", "00")
        assertEquals(listOf("0", "00", "000"), naturalSort.sort(allZeros))
    }

    @Test
    fun comparesArbitrarilyLargeNumbersWithoutOverflow() {
        val small = "track_999999999999999999999999999998.mp3"
        val large = "track_999999999999999999999999999999.mp3"
        val huge = "track_1000000000000000000000000000000.mp3"

        assertEquals(listOf(small, large, huge), naturalSort.sort(listOf(huge, small, large)))
    }

    @Test
    fun handlesEmptyAndDigitOnlyAndMixedStrings() {
        assertEquals(listOf("", "0", "2", "10", "a", "Глава 1"), naturalSort.sort(
            listOf("Глава 1", "10", "", "a", "2", "0"),
        ))
        assertEquals(0, naturalSort.compare("", ""))
        assertEquals(0, naturalSort.comparePaths("", ""))
    }

    @Test
    fun satisfiesComparatorReflexivityAntisymmetryAndTransitivity() {
        val samples = listOf(
            "",
            "0",
            "00",
            "01_a",
            "1_a",
            "1_b",
            "02",
            "10",
            "Глава 1",
            "глава 1",
            "Глава 2",
            "Глава 10",
            "Ель",
            "Ёлка",
            "Жук",
            "a1",
            "a01",
            "a2",
        )
        val comparator = naturalSort.comparator()
        for (a in samples) {
            assertEquals("Reflexivity failed for '$a'", 0, comparator.compare(a, a))
            for (b in samples) {
                val ab = comparator.compare(a, b)
                val ba = comparator.compare(b, a)
                assertTrue("Antisymmetry failed for '$a' vs '$b'", Integer.signum(ab) == -Integer.signum(ba))
                if (ab <= 0) {
                    for (c in samples) {
                        val bc = comparator.compare(b, c)
                        if (bc <= 0) {
                            val ac = comparator.compare(a, c)
                            assertTrue(
                                "Transitivity failed for '$a' <= '$b' <= '$c'",
                                ac <= 0,
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun pathComparatorIsConsistentAcrossEquivalentNormalizedPaths() {
        val samples = listOf(
            "a/b",
            "a//b",
            "a\\b",
            "a/b/c",
            "Том 1/Глава 2",
            "Том 1/Глава 10",
            "Том 1 - Экстра/Глава 1",
            "Том 2/Глава 1",
        )
        val cmp = naturalSort.pathComparator()
        for (a in samples) {
            assertEquals(0, cmp.compare(a, a))
            for (b in samples) {
                assertEquals(-Integer.signum(cmp.compare(b, a)), Integer.signum(cmp.compare(a, b)))
            }
        }
    }
}
