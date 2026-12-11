package com.cactus.goponbox.security

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Persists and toggles launcher icon/label disguise via `<activity-alias>` components.
 *
 * Enabling Calculator Disguise activates [CALCULATOR_LAUNCHER_ALIAS] before disabling
 * [VAULT_LAUNCHER_ALIAS] with [PackageManager.DONT_KILL_APP] while keeping `MainActivity`
 * continuously enabled.
 */
class LauncherDisguiseManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Returns whether Calculator Disguise is currently enabled.
     */
    fun isCalculatorDisguiseEnabled(): Boolean =
        prefs.getBoolean(KEY_CALCULATOR_DISGUISE_ENABLED, false)

    /**
     * Persists [enabled] and updates the launcher `<activity-alias>` component states.
     */
    fun setCalculatorDisguiseEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CALCULATOR_DISGUISE_ENABLED, enabled).commit()
        applyLauncherAlias(enabled)
    }

    /**
     * Synchronizes enabled/disabled component flags on both launcher aliases without killing the app.
     */
    fun applyLauncherAlias(disguiseEnabled: Boolean) {
        val packageManager = appContext.packageManager
        val vaultAlias = ComponentName(appContext, "${appContext.packageName}$VAULT_LAUNCHER_ALIAS")
        val calculatorAlias = ComponentName(appContext, "${appContext.packageName}$CALCULATOR_LAUNCHER_ALIAS")

        if (disguiseEnabled) {
            packageManager.setComponentEnabledSetting(
                calculatorAlias,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            packageManager.setComponentEnabledSetting(
                vaultAlias,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        } else {
            packageManager.setComponentEnabledSetting(
                vaultAlias,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            packageManager.setComponentEnabledSetting(
                calculatorAlias,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "goponbox_security_prefs"
        private const val KEY_CALCULATOR_DISGUISE_ENABLED = "calculator_disguise_enabled"
        const val VAULT_LAUNCHER_ALIAS = ".VaultLauncherAlias"
        const val CALCULATOR_LAUNCHER_ALIAS = ".CalculatorLauncherAlias"
    }
}
