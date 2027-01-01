package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class AskKindTest {
    private fun ask(vararg labels: String) = Choices(labels.mapIndexed { i, label -> Option(optionUuid(i), label) }, false)

    @Test fun binaryAnswersPreserveOrderAndStartEmpty() {
        val question = ask(" No ", "YES")
        assertEquals(AskKind.Toggle, question.askKind())
        assertEquals(optionUuid(1), question.togglePair()?.second?.id)
        assertEquals(optionUuid(1), ask("On", "Off").togglePair()?.first?.id)
        assertNull(question.answer(emptyList(), ""))
        assertEquals(listOf(optionUuid(0)), question.answer(listOf(optionUuid(0)), "")?.ids)
        assertEquals(AskKind.Segmented, ask("Tea", "Coffee").askKind())
        assertEquals(AskKind.MultiToggle, question.copy(multiple = true).askKind())
    }

    @Test fun richOrAmbiguousOptionsStayRows() {
        assertEquals(AskKind.Rows, ask("A").askKind())
        assertEquals(AskKind.Rows, ask("Yes", " yes ").askKind())
        assertEquals(AskKind.Rows, ask("Yes", "A much longer explanation that needs full rows").askKind())
        assertEquals(AskKind.Rows, ask("a", "b", "c", "d", "e").askKind())
        assertEquals(AskKind.Rows, Choices(listOf(Option(optionUuid(0), "Yes", "Charge card"), Option(optionUuid(1), "No")), false).askKind())
        assertEquals(AskKind.Rows, Choices(listOf(Option(optionUuid(0), "Yes"), Option(optionUuid(0), "No")), false).askKind())
        val many = ask("1", "2", "3", "4", "5", "6", "7").copy(multiple = true)
        assertTrue(many.copy(options = many.options.take(6)).valid)
        assertFalse(many.valid)
        assertNull(many.answer(listOf(optionUuid(0)), ""))
        assertEquals(AskKind.Rows, many.askKind())
        assertNull(many.answer(many.options.map { it.id }, ""))
    }

    @Test fun slidersRequireOrderedScaleAndSingleSelection() {
        assertEquals(AskKind.Segmented, ask("Low", "Medium", "High").askKind())
        assertEquals(AskKind.Slider, ask("-5", "0", "5").askKind())
        assertEquals(AskKind.MultiToggle, ask("1", "2", "3").copy(multiple = true).askKind())
        assertEquals(AskKind.Slider, ask("1", "2.5", "4", "10", "20").askKind())
        assertNotEquals(AskKind.Slider, ask("1", "1.0", "4").askKind())
        assertNotEquals(AskKind.Slider, ask("01", "02", "03").askKind())
        assertNotEquals(AskKind.Slider, ask("3", "2", "1").askKind())
    }

    @Test fun structuredLabelsAreStillExactOptions() {
        val cases = listOf(
            AskKind.Date to ask("2028-02-29", "2027-01-01"),
            AskKind.Time to ask("23:59", "00:00"),
            AskKind.Color to ask("#0033fF", "#ffffff"),
            AskKind.Rating to ask("★★★", "★", "★★"),
        )
        for ((kind, question) in cases) {
            assertEquals(kind, question.askKind())
            val second = question.options[1]
            val answer = question.answer(listOf(second.id), "")
            assertEquals(listOf(second.id), answer?.ids)
            assertEquals(second.label, answer?.text)
            assertNull(question.answer(listOf(second.label), ""))
            assertNull(question.answer(emptyList(), ""))
            val multi = question.copy(multiple = true)
            assertEquals(if (kind == AskKind.Rating) AskKind.MultiToggle else kind, multi.askKind())
            val ids = question.options.map { it.id }
            assertEquals(ids, multi.answer(ids.reversed(), "")?.ids)
        }
    }

    @Test fun invalidMixedOrAmbiguousLabelsUseOrdinaryControls() {
        for (question in listOf(
            ask("2027-02-29", "2027-02-28"), ask("2027-01-01", "Tomorrow"),
            ask("23:00", "24:00"), ask("08:30", "08:60"), ask("09:00", "09:00Z"),
            ask("#FFFFFF", "#00000g"), ask("#FFFFFF", "#123"), ask("★", "★★☆"),
        )) assertEquals(AskKind.Segmented, question.askKind())
        assertEquals(AskKind.Rows, ask("#ffffff", "#FFFFFF").askKind())
    }

    @Test fun snapOnlyToOriginalOptionsOrNoSelection() {
        val question = ask("10", "20", "30")
        for (stop in listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f, 0f)) assertNull(question.optionAtStop(stop))
        assertEquals(optionUuid(0), question.optionAtStop(1f)?.id)
        assertEquals(optionUuid(1), question.optionAtStop(1.6f)?.id)
        assertEquals(optionUuid(2), question.optionAtStop(99f)?.id)
        assertNull(ask().optionAtStop(1f))
    }
}
