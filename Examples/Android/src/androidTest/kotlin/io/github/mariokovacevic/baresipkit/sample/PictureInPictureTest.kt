package io.github.mariokovacevic.baresipkit.sample

import android.content.Intent
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.mariokovacevic.baresipkit.sample.model.CallModel
import io.github.mariokovacevic.baresipkit.sample.model.demoRing
import io.github.mariokovacevic.baresipkit.sample.model.endDemoCall
import io.github.mariokovacevic.baresipkit.sample.model.seedDemo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class PictureInPictureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val application = ApplicationProvider.getApplicationContext<SampleApplication>()

    @Test
    fun videoCallKeepsAWindowUntilItEnds() =
        inDemoCall { activity ->
            device.pressHome()
            assertTrue(waitFor { activity.isInPictureInPictureMode })
            assertCallEndClosesTheWindow(activity)
        }

    @Test
    fun buttonOpensTheWindow() =
        inDemoCall { activity ->
            device.findObject(By.res("call.pictureInPicture")).click()
            assertTrue(waitFor { activity.isInPictureInPictureMode })
            assertCallEndClosesTheWindow(activity)
        }

    @Test
    fun audioCallOpensNoWindow() =
        inDemoCall { activity ->
            onMain { demoCall = demoCall?.copy(receivingVideo = false) }
            val gone = device.wait(Until.gone(By.res("call.pictureInPicture")), TIMEOUT)
            assertTrue("${describe(activity)} video=${application.model.demoCall?.receivingVideo} ${screen()} ${activityTasks()}", gone)
            device.pressHome()
            assertFalse(waitFor(SETTLE) { activity.isInPictureInPictureMode })
            onMain { endDemoCall() }
        }

    private fun assertCallEndClosesTheWindow(activity: MainActivity) {
        onMain { endDemoCall() }
        val closed = waitFor { !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        assertTrue("${describe(activity)} ${activityTasks()}", closed)
        application.startActivity(Intent(application, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val restored = waitFor { activity.lifecycle.currentState == Lifecycle.State.RESUMED }
        assertTrue("${activity.lifecycle.currentState} ${activityTasks()}", restored)
        assertNotNull(device.wait(Until.findObject(By.res("tab.doors")), TIMEOUT))
        assertNextCallOpensAndClosesTheWindow(activity)
    }

    private fun assertNextCallOpensAndClosesTheWindow(activity: MainActivity) {
        answerDemoCall()
        assertNotNull(device.wait(Until.findObject(By.res("call.hangup")), TIMEOUT))
        device.pressHome()
        val hidden = waitFor(SETTLE) { activity.lifecycle.currentState == Lifecycle.State.CREATED }
        assertFalse(activityTasks(), hidden)
        assertEquals(Lifecycle.State.STARTED, activity.lifecycle.currentState)
        onMain { endDemoCall() }
        val closed = waitFor { !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        assertTrue("${describe(activity)} ${activityTasks()}", closed)
    }

    private fun answerDemoCall() {
        onMain {
            seedDemo()
            demoRing()
        }
        assertNotNull(device.wait(Until.findObject(By.res("incoming.answer")), TIMEOUT))
        device.findObject(By.res("incoming.answer")).click()
        assertNotNull(device.wait(Until.findObject(By.res("call.pictureInPicture")), TIMEOUT))
    }

    private fun describe(activity: MainActivity): String {
        val decor = activity.window.decorView
        return "${activity.lifecycle.currentState} pip=${activity.isInPictureInPictureMode} focus=${activity.hasWindowFocus()} " +
            "window=${decor.width}x${decor.height}"
    }

    private fun screen(): String {
        val hierarchy = ByteArrayOutputStream().also(device::dumpWindowHierarchy).toString()
        return Regex("resource-id=\"([^\"]+)\"").findAll(hierarchy).joinToString { it.groupValues[1] }
    }

    private fun activityTasks(): String =
        device
            .executeShellCommand("dumpsys activity activities")
            .lines()
            .filter { "* Task{" in it || "ResumedActivity" in it || "* TaskRecord{" in it }
            .joinToString("\n")

    private fun inDemoCall(test: (MainActivity) -> Unit) {
        val intent =
            Intent(application, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_FRESH, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            val firstScreen = if (application.model.demoMode) "tab.doors" else "setup.title"
            assertNotNull(device.wait(Until.findObject(By.res(firstScreen)), TIMEOUT))
            answerDemoCall()
            try {
                test(activity)
            } finally {
                onMain { endDemoCall() }
            }
        }
    }

    private fun onMain(action: CallModel.() -> Unit) = instrumentation.runOnMainSync { application.model.action() }

    private fun waitFor(
        timeout: Long = TIMEOUT,
        condition: () -> Boolean,
    ): Boolean {
        val deadline = SystemClock.uptimeMillis() + timeout
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return true
            SystemClock.sleep(100)
        }
        return condition()
    }

    private companion object {
        const val TIMEOUT = 15_000L
        const val SETTLE = 3_000L
    }
}
