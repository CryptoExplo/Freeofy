// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ShuffleTest {
    @Test fun manualEntriesStayInQueueOrderEvenAtEndOfShuffle() {
        val order = listOf(4, 0, 2, 5, 3, 1)
        val expected = listOf(4, 0, 5, 1, 2, 3)
        assertEquals(expected, prioritizeQueue(order, 1, 4))
        assertEquals(expected, prioritizeQueue(expected, 1, 4))
        assertEquals(order, prioritizeQueue(order, 1, 2))
    }
}
