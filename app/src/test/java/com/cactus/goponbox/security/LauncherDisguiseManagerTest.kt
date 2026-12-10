package com.cactus.goponbox.security

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.cactus.goponbox.MainActivity
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LauncherDisguiseManagerTest {

    private lateinit var context: Context
    private lateinit var disguiseManager: LauncherDisguiseManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("goponbox_security_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        disguiseManager = LauncherDisguiseManager(context)
    }

    @After
    fun tearDown() {
        disguiseManager.setCalculatorDisguiseEnabled(false)
        context.getSharedPreferences("goponbox_security_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun calculatorDisguiseTogglesLauncherAliasesSafelyWithoutDisablingMainActivity() {
        assertFalse(disguiseManager.isCalculatorDisguiseEnabled())

        val pm = context.packageManager
        val mainActivity = ComponentName(context, MainActivity::class.java)
        val vaultAlias = ComponentName(context, "${context.packageName}${LauncherDisguiseManager.VAULT_LAUNCHER_ALIAS}")
        val calculatorAlias = ComponentName(context, "${context.packageName}${LauncherDisguiseManager.CALCULATOR_LAUNCHER_ALIAS}")

        disguiseManager.setCalculatorDisguiseEnabled(true)
        assertTrue(disguiseManager.isCalculatorDisguiseEnabled())
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(calculatorAlias)
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(vaultAlias)
        )
        assertNotEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(mainActivity)
        )

        // Persists across fresh manager instances.
        assertTrue(LauncherDisguiseManager(context).isCalculatorDisguiseEnabled())

        disguiseManager.setCalculatorDisguiseEnabled(false)
        assertFalse(disguiseManager.isCalculatorDisguiseEnabled())
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(vaultAlias)
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(calculatorAlias)
        )
        assertNotEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(mainActivity)
        )
    }
}
