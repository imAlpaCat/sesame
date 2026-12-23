package io.github.imalpacat.sesame

import android.app.ActivityManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.imalpacat.sesame.background.BackgroundScheduler
import io.github.imalpacat.sesame.background.SignInService
import io.github.imalpacat.sesame.core.flow.Trigger
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test fun theServiceStartsAndEndsWithTheRun() {
        val manager = context.getSystemService(ActivityManager::class.java)

        @Suppress("DEPRECATION") // Still answers for one's own services.
        fun running() = manager.getRunningServices(20).any { it.service.className == SignInService::class.java.name && it.foreground }
        val run = (context.applicationContext as SesameApp).container.engine.start(Trigger.Automatic)
        val seen = generateSequence { Thread.sleep(20).let { running() } }.take(250).any { it }
        runBlocking { run.join() }
        assertTrue("never in the foreground", seen)
        assertTrue("still there after the run", generateSequence { Thread.sleep(50).let { running() } }.take(100).any { !it })
    }

    @Test fun enablingAgainDoesNotRestartTheCountdown() {
        scheduler.enable()
        val first = planned().single().id
        scheduler.enable()
        assertEquals(first, planned().single().id)
    }
}
