package io.github.ichiro786.nodandroid.ui.components

import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.NodState.*
import kotlin.math.hypot
import org.junit.Assert.*
import org.junit.Test

class NodFaceTest {
    @Test fun everyStateHasItsOwnFace() = assertEquals(6, NodState.entries.map { it.face() }.toSet().size)

    @Test fun facesReadAsTheConceptDrawsThem() {
        assertTrue("a gentle smile", Idle.face().curve > 0 && Idle.face().curve == Idle.face().drop)
        assertTrue("looks up", Thinking.face().eyeY < Idle.face().eyeY)
        assertEquals("a level mouth", 0f, Working.face().curve)
        assertTrue("wide eyes, round mouth", NeedsYou.face().eyeTall > Idle.face().eyeTall && NeedsYou.face().oh == 1f)
        assertTrue("squints up, open grin", Done.face().lid < 0 && Done.face().eyeTall == 0f && Done.face().drop > Done.face().curve)
        assertTrue("closed eyes", Asleep.face().lid > 0 && Asleep.face().eyeTall == 0f)
    }

    /** The outline was measured from the concept: nine waves between .82 and 1 of the radius. */
    @Test fun theMarkHasNineDeepWaves() {
        val radii = NodCookie.cubics.map { hypot(it.anchor0X - .5f, it.anchor0Y - .5f) * 2 } +
            NodCookie.cubics.map { val p = it.pointAtHalf(); hypot(p.first - .5f, p.second - .5f) * 2 }
        assertEquals(1f, radii.max(), .01f)
        assertEquals(.82f, radii.min(), .01f)
        assertEquals(NodWaves, radii.count { it > .995f })
    }

    private fun androidx.graphics.shapes.Cubic.pointAtHalf() =
        (anchor0X + 3 * control0X + 3 * control1X + anchor1X) / 8 to (anchor0Y + 3 * control0Y + 3 * control1Y + anchor1Y) / 8
}
