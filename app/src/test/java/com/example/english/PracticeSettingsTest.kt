package com.example.english

import com.example.english.data.preferences.Appearance
import com.example.english.ui.screens.question_practice.practiceCount
import org.junit.Assert.assertEquals
import org.junit.Test

class PracticeSettingsTest {
    @Test fun newInstallAndOldWhiteDefaultUseNightPalette() {
        assertEquals("DARK", Appearance.DEFAULT_MODE)
        assertEquals(Appearance.NIGHT, Appearance.background("DARK", null, null))
        assertEquals(Appearance.NIGHT, Appearance.background("DARK", null, 0xFFFFFFFF))
        assertEquals(Appearance.DAY, Appearance.background("LIGHT", null, -1L))
    }

    @Test fun customColorIsSpecificToItsTheme() {
        val dark = 0xFF202830L
        val pale = 0xFFDAD4E5L
        assertEquals(dark, Appearance.background("DARK", null, dark))
        assertEquals(Appearance.DAY, Appearance.background("LIGHT", null, dark))
        assertEquals(pale, Appearance.background("LIGHT", pale, dark))
        assertEquals(Appearance.NIGHT, Appearance.background("DARK", null, pale))
    }

    @Test fun displayedCountFitsTheDeck() {
        assertEquals(0, practiceCount(10, "", 0))
        assertEquals(1, practiceCount(10, "", 1))
        assertEquals(10, practiceCount(10, "", 10))
        assertEquals(10, practiceCount(10, "", 12))
        assertEquals(34, practiceCount(0, "", 34))
    }

    @Test fun invalidCustomCountCannotStartPractice() {
        for (value in listOf("", "0", "-1", "4", "99999999999999")) {
            assertEquals(0, practiceCount(-1, value, 3))
        }
        assertEquals(2, practiceCount(-1, "2", 3))
    }
}
