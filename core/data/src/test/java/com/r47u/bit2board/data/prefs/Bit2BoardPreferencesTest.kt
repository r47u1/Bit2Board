package com.r47u.bit2board.data.prefs

import org.junit.Assert.assertEquals
import org.junit.Test

class Bit2BoardPreferencesTest {

    @Test
    fun testSuggestionBarModeDefaultsAndConstants() {
        val prefs = Bit2BoardPreferences()
        assertEquals(Bit2BoardPreferences.SUGGESTION_BAR_MODE_SCROLLABLE, prefs.suggestionBarMode)
        assertEquals("normal", Bit2BoardPreferences.SUGGESTION_BAR_MODE_NORMAL)
        assertEquals("scrollable", Bit2BoardPreferences.SUGGESTION_BAR_MODE_SCROLLABLE)

        val normalPrefs = prefs.copy(suggestionBarMode = Bit2BoardPreferences.SUGGESTION_BAR_MODE_NORMAL)
        assertEquals(Bit2BoardPreferences.SUGGESTION_BAR_MODE_NORMAL, normalPrefs.suggestionBarMode)
    }

    @Test
    fun testEmojiSuggestionsDefaultAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(true, prefs.emojiSuggestions)

        val disabledPrefs = prefs.copy(emojiSuggestions = false)
        assertEquals(false, disabledPrefs.emojiSuggestions)
    }

    @Test
    fun testPhoneticAutoCorrectDefault() {
        val prefs = Bit2BoardPreferences()
        assertEquals(true, prefs.phoneticAutoCorrect)

        val disabledPrefs = prefs.copy(phoneticAutoCorrect = false)
        assertEquals(false, disabledPrefs.phoneticAutoCorrect)
    }

    @Test
    fun testBit2BoardRememberSuggestionChoiceDefaultAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(false, prefs.bit2boardRememberSuggestionChoice)

        val enabledPrefs = prefs.copy(bit2boardRememberSuggestionChoice = true)
        assertEquals(true, enabledPrefs.bit2boardRememberSuggestionChoice)
    }

    @Test
    fun testFastDeleteEnabledDefaultAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(false, prefs.fastDeleteEnabled)

        val enabledPrefs = prefs.copy(fastDeleteEnabled = true)
        assertEquals(true, enabledPrefs.fastDeleteEnabled)
    }

    @Test
    fun testShowGlobeKeyDefaultAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(true, prefs.showGlobeKey)

        val disabledPrefs = prefs.copy(showGlobeKey = false)
        assertEquals(false, disabledPrefs.showGlobeKey)
    }

    @Test
    fun testShowEmojiKeyDefaultAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(false, prefs.showEmojiKey)

        val enabledPrefs = prefs.copy(showEmojiKey = true)
        assertEquals(true, enabledPrefs.showEmojiKey)
    }

    @Test
    fun testAutoDeleteRecentClipsDefaultsAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(false, prefs.autoDeleteRecentClips)
        assertEquals(24, prefs.autoDeleteRecentClipsDurationHours)

        val updated = prefs.copy(autoDeleteRecentClips = true, autoDeleteRecentClipsDurationHours = 12)
        assertEquals(true, updated.autoDeleteRecentClips)
        assertEquals(12, updated.autoDeleteRecentClipsDurationHours)
    }

    @Test
    fun testAutoSpaceAfterSuggestionPerLanguage() {
        val prefs = Bit2BoardPreferences(autoSpaceAfterSuggestion = true)
        assertEquals(true, prefs.isAutoSpaceAfterSuggestionEnabled("en"))
        assertEquals(true, prefs.isAutoSpaceAfterSuggestionEnabled("bn"))
        assertEquals(true, prefs.isAutoSpaceAfterSuggestionEnabled("tr"))

        val bnDisabled = prefs.copy(autoSpaceAfterSuggestionDisabledLanguages = setOf("bn"))
        assertEquals(true, bnDisabled.isAutoSpaceAfterSuggestionEnabled("en"))
        assertEquals(false, bnDisabled.isAutoSpaceAfterSuggestionEnabled("bn"))
        assertEquals(false, bnDisabled.isAutoSpaceAfterSuggestionEnabled("bn_bit2board"))
        assertEquals(true, bnDisabled.isAutoSpaceAfterSuggestionEnabled("tr"))

        val masterDisabled = bnDisabled.copy(autoSpaceAfterSuggestion = false)
        assertEquals(false, masterDisabled.isAutoSpaceAfterSuggestionEnabled("en"))
        assertEquals(false, masterDisabled.isAutoSpaceAfterSuggestionEnabled("bn"))
        assertEquals(false, masterDisabled.isAutoSpaceAfterSuggestionEnabled("tr"))
        assertEquals(true, masterDisabled.isAutoSpaceAfterSuggestionLanguageEnabled("en"))
        assertEquals(false, masterDisabled.isAutoSpaceAfterSuggestionLanguageEnabled("bn"))
    }

    @Test
    fun testSelectiveDeleteEnabledDefaultAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(true, prefs.selectiveDeleteEnabled)

        val disabledPrefs = prefs.copy(selectiveDeleteEnabled = false)
        assertEquals(false, disabledPrefs.selectiveDeleteEnabled)
    }

    @Test
    fun testLongPressPrimaryShortcutsEnabledDefaultAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(true, prefs.longPressPrimaryShortcutsEnabled)

        val disabledPrefs = prefs.copy(longPressPrimaryShortcutsEnabled = false)
        assertEquals(false, disabledPrefs.longPressPrimaryShortcutsEnabled)
    }

    @Test
    fun testLongPressPrimaryShortcutsSecondaryDefaultAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(true, prefs.longPressPrimaryShortcutsSecondary)

        val primaryPrefs = prefs.copy(longPressPrimaryShortcutsSecondary = false)
        assertEquals(false, primaryPrefs.longPressPrimaryShortcutsSecondary)
    }

    @Test
    fun testSpacebarSwipeModeDefaultsAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(Bit2BoardPreferences.SPACEBAR_MODE_SWIPE_LAYOUT_HOLD_CURSOR, prefs.spacebarSwipeMode)

        val updated = prefs.copy(spacebarSwipeMode = Bit2BoardPreferences.SPACEBAR_MODE_SWIPE_CURSOR_HOLD_LAYOUT)
        assertEquals(Bit2BoardPreferences.SPACEBAR_MODE_SWIPE_CURSOR_HOLD_LAYOUT, updated.spacebarSwipeMode)
    }

    @Test
    fun testVolumeKeyGesturesDefaultsAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(false, prefs.volumeKeyGesturesEnabled)
        assertEquals(Bit2BoardPreferences.VOLUME_ACTION_MOVE_CURSOR, prefs.volumeKeyGestureAction)

        val enabled = prefs.copy(
            volumeKeyGesturesEnabled = true,
            volumeKeyGestureAction = Bit2BoardPreferences.VOLUME_ACTION_SWITCH_LAYOUT
        )
        assertEquals(true, enabled.volumeKeyGesturesEnabled)
        assertEquals(Bit2BoardPreferences.VOLUME_ACTION_SWITCH_LAYOUT, enabled.volumeKeyGestureAction)
    }

    @Test
    fun testFloatingKeyboardPreferencesDefaultsAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(false, prefs.isFloatingMode)
        assertEquals(320.0f, prefs.floatingWidthPortraitDp, 0.01f)
        assertEquals(420.0f, prefs.floatingWidthLandscapeDp, 0.01f)
        assertEquals(1.0f, prefs.floatingHeightScalePortrait, 0.01f)
        assertEquals(0.95f, prefs.floatingHeightScaleLandscape, 0.01f)
        assertEquals(0.5f, prefs.floatingOffsetRatioXPortrait, 0.01f)
        assertEquals(0.7f, prefs.floatingOffsetRatioYPortrait, 0.01f)

        val updated = prefs.copy(
            isFloatingMode = true,
            floatingWidthPortraitDp = 300.0f,
            floatingHeightScalePortrait = 0.85f,
            floatingOffsetRatioXPortrait = 0.4f,
            floatingOffsetRatioYPortrait = 0.6f
        )
        assertEquals(true, updated.isFloatingMode)
        assertEquals(300.0f, updated.floatingWidthPortraitDp, 0.01f)
        assertEquals(0.85f, updated.floatingHeightScalePortrait, 0.01f)
        assertEquals(0.4f, updated.floatingOffsetRatioXPortrait, 0.01f)
        assertEquals(0.6f, updated.floatingOffsetRatioYPortrait, 0.01f)
    }

    @Test
    fun testShowEmojiRowDefaultAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(false, prefs.showEmojiRow)
        assertEquals(emptyList<String>(), prefs.recentEmojis)
        org.junit.Assert.assertTrue(
            "drawerTools must contain EMOJI_ROW_TOGGLE by default",
            prefs.drawerTools.contains("EMOJI_ROW_TOGGLE")
        )

        val updated = prefs.copy(
            showEmojiRow = true,
            recentEmojis = listOf("😊", "🔥")
        )
        assertEquals(true, updated.showEmojiRow)
        assertEquals(listOf("😊", "🔥"), updated.recentEmojis)
    }

    @Test
    fun testLearnedWordsMinOccurrencesDefaultAndMutation() {
        val prefs = Bit2BoardPreferences()
        assertEquals(2, Bit2BoardPreferences.DEFAULT_LEARNED_WORDS_MIN_OCCURRENCES)
        assertEquals(1, Bit2BoardPreferences.MIN_LEARNED_WORDS_OCCURRENCES)
        assertEquals(5, Bit2BoardPreferences.MAX_LEARNED_WORDS_OCCURRENCES)
        assertEquals(2, prefs.learnedWordsMinOccurrences)

        val stricter = prefs.copy(learnedWordsMinOccurrences = 4)
        assertEquals(4, stricter.learnedWordsMinOccurrences)

        val instant = prefs.copy(learnedWordsMinOccurrences = 1)
        assertEquals(1, instant.learnedWordsMinOccurrences)
    }
}
