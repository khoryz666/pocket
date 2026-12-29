package io.github.khoryz666.pocket

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import io.github.khoryz666.pocket.ui.Jeans
import io.github.khoryz666.pocket.ui.QUIET
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTest {
    /** The contrast that WCAG AA asks for: 4.5 for text, 3 for large text and marks. */
    @Test fun `every colour scheme can be read by day and by night`() {
        for (jeans in Jeans.entries) for ((time, it) in listOf("day" to jeans.day, "night" to jeans.night)) {
            fun check(what: String, ink: Color, on: Color, least: Double) {
                val (a, b) = listOf(ink.compositeOver(on).luminance(), on.luminance()).sortedDescending()
                val contrast = (a + 0.05) / (b + 0.05)
                assertTrue("${jeans.label} $time, $what: %.1f".format(contrast), contrast >= least)
            }
            check("page", it.onPage.copy(alpha = QUIET), it.page, 4.5)
            check("card", it.onCard.copy(alpha = QUIET), it.card, 4.5)
            check("accent", it.accent, it.card, 4.5)
            check("cloth", it.onCloth, it.cloth, 4.5)
            check("tab", it.onCloth.copy(alpha = QUIET), it.cloth, 3.0) // Large and bold.
            check("thread", it.thread, it.cloth, 3.0)
            check("rivet", it.onRivet, it.rivet, 4.5)
        }
    }
}
