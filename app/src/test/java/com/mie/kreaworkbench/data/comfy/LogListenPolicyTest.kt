package com.mie.kreaworkbench.data.comfy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r76：自动监听与手动开关状态机。 */
class LogListenPolicyTest {

    private fun reduce(cur: LogListenSnapshot, event: LogListenEvent) = reduceLogListen(cur, event)

    @Test
    fun ownJobStartsAutoListenAndStopsWhenRoundEnds() {
        val start = reduce(LogListenSnapshot(), LogListenEvent.OwnGenerating(true))
        assertEquals(LogListenCmd.START, start.cmd)
        assertEquals(LogListenKind.AUTO, start.next.kind)
        assertTrue(start.next.switchOn)

        val again = reduce(start.next, LogListenEvent.OwnGenerating(true))
        assertEquals(LogListenCmd.NONE, again.cmd)

        val end = reduce(again.next, LogListenEvent.OwnGenerating(false))
        assertEquals(LogListenCmd.STOP, end.cmd)
        assertEquals(LogListenKind.ROUND_DONE, end.next.kind)
        assertFalse(end.next.switchOn)
    }

    @Test
    fun idleDoesNotAutoListen() {
        val idle = reduce(LogListenSnapshot(), LogListenEvent.OwnGenerating(false))
        assertEquals(LogListenCmd.NONE, idle.cmd)
        assertEquals(LogListenKind.IDLE, idle.next.kind)
        assertFalse(idle.next.switchOn)
    }

    @Test
    fun manualListenStopsAfterBusyRoundGoesIdle() {
        var snap = LogListenSnapshot(lastQueue = 2)
        val on = reduce(snap, LogListenEvent.UserOn)
        assertEquals(LogListenCmd.START, on.cmd)
        assertEquals(LogListenKind.MANUAL, on.next.kind)
        assertTrue(on.next.seenBusy)

        snap = on.next
        val still = reduce(snap, LogListenEvent.Queue(1))
        assertEquals(LogListenCmd.NONE, still.cmd)
        assertTrue(still.next.switchOn)

        val done = reduce(still.next, LogListenEvent.Queue(0))
        assertEquals(LogListenCmd.STOP, done.cmd)
        assertEquals(LogListenKind.ROUND_DONE, done.next.kind)
        assertFalse(done.next.switchOn)
    }

    @Test
    fun openingSwitchOnEmptyQueueDoesNotImmediatelyStop() {
        val on = reduce(LogListenSnapshot(lastQueue = 0), LogListenEvent.UserOn)
        assertEquals(LogListenCmd.START, on.cmd)
        assertTrue(on.next.switchOn)
        assertFalse(on.next.seenBusy)

        val stillIdle = reduce(on.next, LogListenEvent.Queue(0))
        assertEquals(LogListenCmd.NONE, stillIdle.cmd)
        assertTrue(stillIdle.next.switchOn)
        assertEquals(LogListenKind.MANUAL, stillIdle.next.kind)

        val busy = reduce(stillIdle.next, LogListenEvent.Queue(1))
        assertTrue(busy.next.seenBusy)
        assertEquals(LogListenCmd.NONE, busy.cmd)

        val done = reduce(busy.next, LogListenEvent.Queue(0))
        assertEquals(LogListenCmd.STOP, done.cmd)
        assertEquals(LogListenKind.ROUND_DONE, done.next.kind)
        assertFalse(done.next.switchOn)
    }

    @Test
    fun unknownQueueOnOpenWaitsUntilBusyThenIdle() {
        val on = reduce(LogListenSnapshot(), LogListenEvent.UserOn)
        assertFalse(on.next.seenBusy)
        val zero = reduce(on.next, LogListenEvent.Queue(0))
        assertTrue(zero.next.switchOn)
        assertEquals(LogListenCmd.NONE, zero.cmd)
        val busy = reduce(zero.next, LogListenEvent.Queue(3))
        val done = reduce(busy.next, LogListenEvent.Queue(0))
        assertEquals(LogListenCmd.STOP, done.cmd)
    }

    @Test
    fun manualOffUnsubscribesImmediately() {
        val on = reduce(LogListenSnapshot(lastQueue = 0), LogListenEvent.UserOn)
        val off = reduce(on.next, LogListenEvent.UserOff)
        assertEquals(LogListenCmd.STOP, off.cmd)
        assertFalse(off.next.switchOn)
        assertEquals(LogListenKind.IDLE, off.next.kind)
    }

    @Test
    fun userOffDuringOwnJobMutesAutoUntilRoundEnds() {
        val auto = reduce(LogListenSnapshot(), LogListenEvent.OwnGenerating(true))
        val off = reduce(auto.next, LogListenEvent.UserOff)
        assertEquals(LogListenCmd.STOP, off.cmd)
        assertTrue(off.next.userMutedAuto)
        assertFalse(off.next.switchOn)

        val stillMuted = reduce(off.next, LogListenEvent.OwnGenerating(true))
        assertEquals(LogListenCmd.NONE, stillMuted.cmd)
        assertFalse(stillMuted.next.switchOn)

        val ended = reduce(stillMuted.next, LogListenEvent.OwnGenerating(false))
        assertFalse(ended.next.userMutedAuto)

        val nextJob = reduce(ended.next, LogListenEvent.OwnGenerating(true))
        assertEquals(LogListenCmd.START, nextJob.cmd)
        assertEquals(LogListenKind.AUTO, nextJob.next.kind)
    }

    @Test
    fun unsupportedStopsListenAndIgnoresManualOn() {
        val auto = reduce(LogListenSnapshot(), LogListenEvent.OwnGenerating(true))
        val bad = reduce(auto.next, LogListenEvent.MarkUnsupported)
        assertEquals(LogListenKind.UNSUPPORTED, bad.next.kind)
        assertEquals(LogListenCmd.STOP, bad.cmd)
        assertFalse(bad.next.switchOn)

        val click = reduce(bad.next, LogListenEvent.UserOn)
        assertEquals(LogListenCmd.NONE, click.cmd)
        assertFalse(click.next.switchOn)
        assertEquals(LogListenKind.UNSUPPORTED, click.next.kind)
    }
}
