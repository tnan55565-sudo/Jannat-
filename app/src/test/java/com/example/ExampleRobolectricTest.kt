package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.control.DeviceController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Jannat", appName)
    }

    @Test
    fun `device controller reports battery and time actions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = DeviceController(context)
        val batteryResult = controller.executeAction("CHECK_BATTERY")
        val timeResult = controller.executeAction("CHECK_TIME_DATE")

        assertTrue(batteryResult.executed)
        assertTrue(timeResult.executed)
        assertTrue(batteryResult.detailMessage.contains("Battery"))
    }
}
