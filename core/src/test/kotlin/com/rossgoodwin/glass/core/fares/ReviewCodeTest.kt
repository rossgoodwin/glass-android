package com.rossgoodwin.glass.core.fares

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReviewCodeTest {
    @Test fun theDigestIsWholeAndNotOfNothing() {
        assertTrue(Regex("[0-9a-f]{64}").matches(ReviewCode.DIGEST))
        for (t in listOf("", " - ", "GLASS", "REVIEW", ReviewCode.DIGEST)) assertFalse(ReviewCode.opens(t), t)
    }

    @Test fun theDigestIsSha256() =
        assertEquals("b5d4045c3f466fa91fe2cc6abe79232a1a57cdf104f7a26e716e0a1e2789df78", ReviewCode.digest("abc"))

    @Test fun spacesDashesAndCaseDontMatter() {
        val d = ReviewCode.digest("ABCD2345")
        for (t in listOf("ABCD-2345", "abcd 2345", " AbCd\u20132345\n")) assertTrue(ReviewCode.opens(t, d), t)
        assertFalse(ReviewCode.opens("ABCD2346", d))
    }
}
