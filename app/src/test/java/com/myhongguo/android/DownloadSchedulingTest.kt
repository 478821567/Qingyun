package com.myhongguo.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSchedulingTest {

    @Test
    fun concurrencyLimitClampsToSupportedRange() {
        assertEquals(MIN_CONCURRENT_DOWNLOADS, DownloadScheduling.concurrencyLimit(0))
        assertEquals(MIN_CONCURRENT_DOWNLOADS, DownloadScheduling.concurrencyLimit(-3))
        assertEquals(DEFAULT_MAX_CONCURRENT, DownloadScheduling.concurrencyLimit(DEFAULT_MAX_CONCURRENT))
        assertEquals(MAX_CONCURRENT_DOWNLOADS, DownloadScheduling.concurrencyLimit(99))
    }

    @Test
    fun nextQueuedSkipsActiveAndFinishedRows() {
        val rows = listOf(
            "a" to DownloadState.DOWNLOADING,
            "b" to DownloadState.QUEUED,
            "c" to DownloadState.COMPLETED,
            "d" to DownloadState.QUEUED,
            "e" to DownloadState.PAUSED,
        )
        assertEquals(listOf("b"), DownloadScheduling.nextQueued(rows, activeIds = setOf("a"), slots = 1))
        assertEquals(listOf("b", "d"), DownloadScheduling.nextQueued(rows, activeIds = setOf("a"), slots = 2))
    }

    @Test
    fun nextQueuedIgnoresRowsAlreadyRunning() {
        val rows = listOf("b" to DownloadState.QUEUED, "d" to DownloadState.QUEUED)
        assertEquals(listOf("d"), DownloadScheduling.nextQueued(rows, activeIds = setOf("b"), slots = 2))
    }

    @Test
    fun nextQueuedReturnsNothingWhenNoSlotLeft() {
        val rows = listOf("b" to DownloadState.QUEUED)
        assertTrue(DownloadScheduling.nextQueued(rows, activeIds = emptySet(), slots = 0).isEmpty())
        assertTrue(DownloadScheduling.nextQueued(emptyList(), activeIds = emptySet(), slots = 2).isEmpty())
    }
}
