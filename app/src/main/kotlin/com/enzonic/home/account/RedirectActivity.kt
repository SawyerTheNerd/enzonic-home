package com.enzonic.home.account

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.enzonic.home.graph
import com.enzonic.home.settings.SettingsActivity
import com.enzonic.home.settings.SettingsPage
import com.enzonic.home.ui.open

/** Receives enzonic://oauth/callback at the end of sign-in. Exported, so it only passes the address on. */
class RedirectActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        receive(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        intent.dataString?.let(graph.account::handleRedirect)
        open(
            Intent(this, SettingsActivity::class.java)
                .putExtra(SettingsActivity.PAGE, SettingsPage.ACCOUNT.key)
                // Clears the browser tab that sits on top of settings.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
