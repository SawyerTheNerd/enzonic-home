package com.enzonic.home.apps

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Locks the screen and opens recent apps, which Android lets only an accessibility service do. It asks for no events and
 * can't see what is on the screen.
 */
class ScreenControl : AccessibilityService() {
    override fun onServiceConnected() {
        running = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        running = null
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    companion object {
        private var running: ScreenControl? = null

        val isOn get() = running != null

        /** False when the user hasn't turned the service on. */
        fun lock() = running?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true
        fun recents() = running?.performGlobalAction(GLOBAL_ACTION_RECENTS) == true

        fun settings(context: Context): Intent {
            val name = ComponentName(context, ScreenControl::class.java).flattenToString()
            return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                // Settings scrolls to and highlights the entry on phones that know these extras.
                .putExtra(":settings:fragment_args_key", name)
                .putExtra(":settings:show_fragment_args", android.os.Bundle().apply { putString(":settings:fragment_args_key", name) })
        }
    }
}

/** The parts of Android that gestures and icons can reach. Each call says whether it worked. */
class PhoneActions(private val activity: Activity) {
    private val camera = activity.getSystemService(CameraManager::class.java)
    private var torch = false
    private val watcher = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, enabled: Boolean) {
            if (id == flash) torch = enabled
        }
    }
    private val flash: String? by lazy {
        runCatching {
            camera.cameraIdList.firstOrNull { camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        }.getOrNull()
    }

    init {
        runCatching { camera.registerTorchCallback(watcher, null) }
    }

    val hasTorch get() = flash != null

    fun release() {
        runCatching { camera.unregisterTorchCallback(watcher) }
    }

    fun toggleTorch(): Boolean = runCatching { camera.setTorchMode(flash!!, !torch) }.isSuccess

    fun openShade() = statusBar("expandNotificationsPanel")
    fun openQuickSettings() = statusBar("expandSettingsPanel")

    /** No public API opens the shade. Launchers have used this call since Android 4.2. */
    @SuppressLint("WrongConstant", "PrivateApi")
    private fun statusBar(method: String) = runCatching {
        Class.forName("android.app.StatusBarManager").getMethod(method).invoke(activity.getSystemService("statusbar"))
    }.isSuccess

    fun openAssistant() = start(Intent(Intent.ACTION_VOICE_COMMAND)) || start(Intent(Intent.ACTION_ASSIST))
    fun openWallpaper() = start(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), null))
    fun openPhoneSettings() = start(Intent(Settings.ACTION_SETTINGS))
    fun start(intent: Intent) = runCatching { activity.startActivity(intent) }.isSuccess
}
