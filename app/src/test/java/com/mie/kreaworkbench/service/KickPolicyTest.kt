package com.mie.kreaworkbench.service

import org.junit.Assert.assertEquals
import org.junit.Test

class KickPolicyTest {
    @Test
    fun `paused offline is not kicked`() {
        assertEquals(false, shouldKickOnReconcile("paused", online = false))
    }

    @Test
    fun `paused online is kicked`() {
        assertEquals(true, shouldKickOnReconcile("paused", online = true))
    }

    @Test
    fun `other states are kicked even offline`() {
        for (state in listOf("queued", "running", "submitting", "upload_fail_ask", "")) {
            assertEquals("state=$state", true, shouldKickOnReconcile(state, online = false))
        }
    }

    @Test
    fun `everything is kicked when online`() {
        for (state in listOf("paused", "queued", "running", "submitting", "upload_fail_ask", "")) {
            assertEquals("state=$state", true, shouldKickOnReconcile(state, online = true))
        }
    }

    @Test
    fun `cancelled tasks refuse every non-cancelled live write`() {
        // r62：取消后迟到的下载进度（downloading / 0 KB/s）与下载失败回写都必须被丢弃
        for (phase in listOf("downloading", "running", "queued", "failed", "success", "paused", "uploading")) {
            assertEquals("marker phase=$phase", true, dropLiveWriteAfterCancel(phase, cancelled = true, stopped = false))
            assertEquals("flag phase=$phase", true, dropLiveWriteAfterCancel(phase, cancelled = false, stopped = true))
        }
        assertEquals("cancelled itself is allowed", false, dropLiveWriteAfterCancel("cancelled", cancelled = true, stopped = true))
    }

    @Test
    fun `failed tasks can still retry`() {
        // 只有 cancelled 是死路：failed → 进行中 的手动重试不受影响
        assertEquals(false, dropLiveWriteAfterCancel("running", cancelled = false, stopped = false))
        assertEquals(false, dropLiveWriteAfterCancel("submitting", cancelled = false, stopped = false))
    }
}
