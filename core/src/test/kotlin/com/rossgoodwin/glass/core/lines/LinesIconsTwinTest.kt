package com.rossgoodwin.glass.core.lines

import kotlin.test.Test
import kotlin.test.assertTrue

// The pictures' twin (twins/lines/icons.json): every picture, every word rule, the motions' CSS and the pick for every
// written passage and for the road's passages on random walks, each held to the page's own answer. The ops
// (LinesTwin.ICON_OPS, in LinesPrintTwinTest.kt) carry the names the page's answers were written under, and the run
// is the shared one.
class LinesIconsTwinTest {
    @Test fun icons() {
        LinesFixtures.words()
        val r = LinesTwin.run("icons.json", LinesTwin.ICON_OPS)
        assertTrue(r.missing.isEmpty() && r.bad == 0, "the pictures and the page disagree:\n  " + r.faults.take(25).joinToString("\n  "))
    }
}
