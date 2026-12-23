package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.ui.unit.*
import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

class ReactionSurfaceTest {
    @Test fun oppositeCornerAndTinyWindowStayInBounds() {
        val window = IntSize(360, 640)
        val popup = IntSize(300, 210)
        val row = IntRect(0, 400, 360, 630)
        fun at(x: Int, y: Int, size: IntSize = window) =
            MessagePosition(IntOffset(x, y), 12).calculatePosition(row, size, LayoutDirection.Ltr, popup)
        assertEquals(IntOffset(48, 378), at(359, 200))
        assertEquals(12, at(0, 0).x)
        assertEquals(IntOffset.Zero, at(0, 0, IntSize(120, 120)))
    }

    @Test fun optimisticRemovalKeepsOtherActorsAndOriginalForRollback() {
        val message = Message("m", "assistant", reaction = "👍",
            reactions = listOf(Reaction("user", "👍"), Reaction("assistant", "👍")))
        assertEquals(listOf("assistant"), message.withMyReaction(null).reactionActors()["👍"])
        assertEquals(listOf("user"), message.withMyReaction("😂").reactionActors()["😂"])
        assertEquals(2, message.reactionActors().getValue("👍").size)
    }

    @Test fun emojiSectionsKeepToneVariantsTogether() {
        val groups = emojiGroups(sequenceOf("😀 grinning face", "👋 waving hand", "👋🏻 waving hand: light skin tone", "🐵 monkey face"))
        assertEquals(2, emojiSections(groups).getValue("People").getValue("waving hand").size)
        assertEquals(groups.size, emojiSections(groups).values.sumOf { it.size })
    }
}
