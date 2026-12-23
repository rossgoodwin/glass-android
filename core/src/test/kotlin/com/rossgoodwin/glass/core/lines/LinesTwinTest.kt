package com.rossgoodwin.glass.core.lines

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

// The four twins of the story logic (the backdrop, the field, the road, the tree), through one harness. One test a
// twin, so that where the author's files are absent each is skipped or run by what it needs: the field needs nothing
// of the story's, and runs everywhere.
class LinesTwinTest {
    private fun twin(f: String, cases: Int) {
        assertEquals(cases, LinesTwin.load(f)["cases"]?.array?.size, f)
        val faults = LinesTwin.run(f, LinesTwin.OPS).faults
        if (faults.isNotEmpty()) fail("the port and the page disagree:\n  " + faults.take(25).joinToString("\n  "))
    }

    @Test fun backdrop() = twin("backdrop.json", 33)
    @Test fun field() = twin("field.json", 307)
    @Test fun road() = twin("road.json", 51)
    @Test fun tree() = twin("tree.json", 102)
}
