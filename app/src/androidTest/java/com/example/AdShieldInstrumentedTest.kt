package com.example

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device/Emulator Instrumented Tests for ADSHIELD.
 * Run on a real Android device or emulator after granting VPN permission:
 * gradle :app:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class AdShieldInstrumentedTest {

    @Test
    fun verifyBuiltInBlocklistAndEngineInitialization() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as AdShieldApplication
        app.container.ensureInitialized()

        assertTrue(app.container.filterEngine.loadedRuleCount > 0)
        assertEquals(
            FilterAction.BLOCKED,
            app.container.filterEngine.evaluateDomain("doubleclick.net", FilterLayer.DNS).action
        )
        assertEquals(
            FilterAction.BLOCKED,
            app.container.filterEngine.evaluateDomain("dns.google", FilterLayer.DNS).action
        )
        assertEquals(
            FilterAction.ALLOWED,
            app.container.filterEngine.evaluateDomain("example.com", FilterLayer.DNS).action
        )
    }
}
