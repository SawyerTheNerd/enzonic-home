package com.enzonic.home.focus

import android.app.Activity
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal

/** Checks that the person holding the phone can unlock it, with a fingerprint, face, PIN, pattern or password. */
object Owner {
    fun canConfirm(activity: Activity): Boolean = activity.getSystemService(KeyguardManager::class.java).isDeviceSecure

    /** Calls [done] with false when it is cancelled, fails, or the phone has no screen lock. */
    fun confirm(activity: Activity, title: String, done: (Boolean) -> Unit) {
        if (!canConfirm(activity)) return done(false)
        val prompt = BiometricPrompt.Builder(activity).setTitle(title).apply {
            if (Build.VERSION.SDK_INT >= 30) {
                setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
            } else {
                @Suppress("DEPRECATION")
                setDeviceCredentialAllowed(true)
            }
        }.build()
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done(true)
            override fun onAuthenticationError(code: Int, message: CharSequence) = done(false)
        }
        runCatching { prompt.authenticate(CancellationSignal(), activity.mainExecutor, callback) }.onFailure { done(false) }
    }
}
