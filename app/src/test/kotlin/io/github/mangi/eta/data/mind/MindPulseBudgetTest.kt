package io.github.mangi.eta.data.mind

import org.junit.Assert.assertEquals
import org.junit.Test

class MindPulseBudgetTest {
    private val now = 1_800_000_000_000L

    @Test
    fun usedInWindowCountsOnlyLast24Hours() {
        val entries = listOf(
            MindPulseBudget.Entry(now - MindPulseBudget.WINDOW_MS - 1, 1_000),
            MindPulseBudget.Entry(now - MindPulseBudget.WINDOW_MS + 1, 2_000),
            MindPulseBudget.Entry(now, 3_000),
            MindPulseBudget.Entry(now + 60_000, 4_000),
        )
        assertEquals(5_000, MindPulseBudget.usedInWindow(entries, now))
    }

    @Test
    fun pruneDropsExpiredAndCapsEntries() {
        val entries = (0 until MindPulseBudget.MAX_ENTRIES + 10).map { index ->
            MindPulseBudget.Entry(now - index * 1_000L, 10)
        } + MindPulseBudget.Entry(now - MindPulseBudget.WINDOW_MS - 1, 10)
        val pruned = MindPulseBudget.prune(entries, now)
        assertEquals(MindPulseBudget.MAX_ENTRIES, pruned.size)
        assertEquals(pruned.sortedBy { it.atMs }, pruned)
    }

    @Test
    fun encodeDecodeRoundTripsAndToleratesGarbage() {
        val entries = listOf(
            MindPulseBudget.Entry(now - 1_000, 123),
            MindPulseBudget.Entry(now, 456),
        )
        assertEquals(entries, MindPulseBudget.decode(MindPulseBudget.encode(entries)))
        assertEquals(emptyList<MindPulseBudget.Entry>(), MindPulseBudget.decode(null))
        assertEquals(emptyList<MindPulseBudget.Entry>(), MindPulseBudget.decode("not json"))
        assertEquals(emptyList<MindPulseBudget.Entry>(), MindPulseBudget.decode("[{\"at\":0}]"))
    }
}
