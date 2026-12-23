package io.github.ichiro786.nodandroid.ui.screens

import org.junit.Assert.*
import org.junit.Test

class ReactionTest {
    @Test fun onlyDeliberateLeftDragsClaimReply() {
        assertTrue(startsReply(-20f, 4f))
        assertFalse(startsReply(-10f, 11f))
        assertFalse(startsReply(20f, 0f))
        assertFalse(startsReply(0f, 0f))
    }

    @Test fun quickChoicesPrioritizeCurrentThenFrequencyWithRecencyBreakingTies() {
        val history = listOf("👍", "😄", "🎉", "🎉", "✨")
        assertEquals(listOf("😄", "🎉", "👍", "✨"), quickReactions("😄", history))
        assertEquals(4, quickReactions(null, emptyList()).distinct().size)
    }

    @Test fun skinToneChoicesPreserveHairAndFamilyVariants() {
        val groups = emojiGroups(sequenceOf("👩 woman", "👩‍🦰 woman: red hair", "👩🏻‍🦰 woman: light skin tone, red hair",
            "👩‍❤️‍👨 couple with heart: woman, man", "👩🏻‍❤️‍👨🏼 couple with heart: woman, man, light skin tone, medium-light skin tone"))
        assertEquals(listOf("👩"), groups["woman"])
        assertEquals(listOf("👩‍🦰", "👩🏻‍🦰"), groups["woman: red hair"])
        assertEquals(2, groups["couple with heart: woman, man"]?.size)
    }

    @Test fun emptyAssetLinesDoNotBecomeBlankButtons() {
        assertTrue(emojiGroups(sequenceOf("", " ", "# heading")).isEmpty())
    }
}
