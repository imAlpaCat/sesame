package io.github.imalpacat.tidepass

import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.imalpacat.tidepass.background.BackgroundScheduler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SchedulerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scheduler = BackgroundScheduler(context)

    private fun planned(): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(BackgroundScheduler.NEXT).get().filter { !it.state.isFinished }

    @Before @After
    fun off() {
        scheduler.disable()
    }

    @Test fun switchingOffAndOnKeepsTheCheckAtTheEndOfTheSession() {
        scheduler.enable(HOUR)
        val first = planned().single()
        assertEquals(HOUR + 30_000, first.initialDelayMillis)

        scheduler.disable()
        assertEquals(emptyList<WorkInfo>(), planned())

        scheduler.enable(HOUR)
        assertEquals(HOUR + 30_000, planned().single().initialDelayMillis)
    }

    @Test fun enablingAgainLeavesThePlannedCheckAlone() {
        scheduler.enable(HOUR)
        val first = planned().single().id
        scheduler.enable(2 * HOUR)
        assertEquals(first, planned().single().id)
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
