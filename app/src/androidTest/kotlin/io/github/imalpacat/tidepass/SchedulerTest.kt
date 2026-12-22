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
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(BackgroundScheduler.PERIODIC).get().filter { !it.state.isFinished }

    @Before @After
    fun off() {
        scheduler.disable()
    }

    @Test fun switchingOffAndOnBringsTheSafetyNetBack() {
        scheduler.enable()
        assertEquals(1, planned().size)
        scheduler.disable()
        assertEquals(0, planned().size)
        scheduler.enable()
        assertEquals(1, planned().size)
    }

    @Test fun enablingAgainDoesNotRestartTheCountdown() {
        scheduler.enable()
        val first = planned().single().id
        scheduler.enable()
        assertEquals(first, planned().single().id)
    }
}
