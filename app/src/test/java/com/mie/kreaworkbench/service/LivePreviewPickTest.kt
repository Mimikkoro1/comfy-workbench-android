package com.mie.kreaworkbench.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LivePreviewPickTest {
    private fun job(
        id: String,
        phase: String,
        mode: String = "custom",
        createdAt: Long = 0L,
    ) = LiveJob(clientJobId = id, mode = mode, phase = phase, createdAt = createdAt)

    @Test
    fun `old running plus new submitting picks the running job`() {
        val jobs = listOf(job("new", "submitting", createdAt = 2), job("old", "running", createdAt = 1))
        assertEquals("old", pickLivePreviewJob(jobs)?.clientJobId)
    }

    @Test
    fun `old running plus new uploading picks the running job`() {
        val jobs = listOf(job("new", "uploading", createdAt = 2), job("old", "running", createdAt = 1))
        assertEquals("old", pickLivePreviewJob(jobs)?.clientJobId)
    }

    @Test
    fun `old running plus new upload_ask picks the running job`() {
        val jobs = listOf(job("new", "upload_ask", createdAt = 2), job("old", "running", createdAt = 1))
        assertEquals("old", pickLivePreviewJob(jobs)?.clientJobId)
    }

    @Test
    fun `old downloading plus new queued picks the downloading job`() {
        val jobs = listOf(job("new", "queued", createdAt = 2), job("old", "downloading", createdAt = 1))
        assertEquals("old", pickLivePreviewJob(jobs)?.clientJobId)
    }

    @Test
    fun `only submitting or queued returns null`() {
        assertNull(pickLivePreviewJob(listOf(job("a", "submitting"), job("b", "queued"))))
    }

    @Test
    fun `mode filter skips running jobs of another mode`() {
        val jobs = listOf(
            job("other", "running", mode = "gen", createdAt = 2),
            job("mine", "running", mode = "custom", createdAt = 1),
        )
        assertEquals("mine", pickLivePreviewJob(jobs, mode = "custom")?.clientJobId)
        assertNull(pickLivePreviewJob(listOf(job("other", "running", mode = "gen")), mode = "custom"))
    }

    @Test
    fun `terminal old job plus new submitting returns null`() {
        assertNull(
            pickLivePreviewJob(
                listOf(job("new", "submitting", createdAt = 2), job("old", "cancelled", createdAt = 1)),
            ),
        )
        assertNull(
            pickLivePreviewJob(
                listOf(job("new", "submitting", createdAt = 2), job("old", "failed", createdAt = 1)),
            ),
        )
    }

    @Test
    fun `pickProgressJob still prefers the newest progress phase`() {
        val jobs = listOf(job("new", "submitting", createdAt = 2), job("old", "running", createdAt = 1))
        assertEquals("new", pickProgressJob(jobs)?.clientJobId)
        assertEquals("old", pickLivePreviewJob(jobs)?.clientJobId)
    }
}
