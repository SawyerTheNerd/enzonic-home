package com.enzonic.home

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.enzonic.home.apps.addNewApps
import com.enzonic.home.apps.seedIfNeeded
import com.enzonic.home.apps.watchNewAppsSetting
import com.enzonic.home.ui.home.HomeScreen
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.home.PendingWidget
import com.enzonic.home.ui.home.WidgetPlacer
import com.enzonic.home.ui.onboarding.Welcome
import com.enzonic.home.ui.theme.HomeTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

/** The home screen itself. There is one, it never finishes, and pressing Home always comes back to it. */
class HomeActivity : ComponentActivity() {
    private lateinit var state: HomeState

    /** True while another app is in front, so the Home button returns to the page that was open. */
    private var away = false

    /** A widget that was already waiting when this activity was made, until its answer is known. */
    private var leftover: PendingWidget? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val clear = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(clear, clear)
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false

        val graph = graph
        state = HomeState(graph, this, lifecycleScope + AndroidUiDispatcher.Main)
        state.widgets.bindLauncher = bindLauncher()
        leftover = graph.pendingWidget.value

        // Always handled: there is nothing behind Home to go back to.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                state.back()
            }
        })
        lifecycleScope.launch { seedIfNeeded(graph) }
        lifecycleScope.launch { watchNewAppsSetting(graph) }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { addNewApps(state) } }
        lifecycleScope.launch {
            // Upright unless the user allows turning; then the phone's own rotation setting decides.
            graph.appearance.state.map { it.rotate }.distinctUntilChanged().collect { turns ->
                requestedOrientation =
                    if (turns) ActivityInfo.SCREEN_ORIENTATION_USER else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }

        setContent {
            val appearance by graph.appearance.state.collectAsStateWithLifecycle()
            val device by graph.device.state.collectAsStateWithLifecycle()
            HomeTheme(appearance) { if (device.onboarded) HomeScreen(state) else Welcome(state) }
        }
    }

    /**
     * Not registerForActivityResult: its request codes are remembered in saved state, and Android can end Home behind
     * its "allow widgets" question without having saved any. A fixed code is understood by whichever Home gets it.
     */
    private fun bindLauncher() = object : ActivityResultLauncher<Intent>() {
        override val contract: ActivityResultContract<Intent, *> = ActivityResultContracts.StartActivityForResult()

        @Suppress("DEPRECATION")
        override fun launch(input: Intent, options: ActivityOptionsCompat?) {
            startActivityForResult(input, BIND_REQUEST, options?.toBundle())
        }

        override fun unregister() = Unit
    }

    /**
     * A restart can lose the answer altogether. By the time Home has focus any answer has arrived and no question is
     * in front, so what Android did with the id is the answer: bound goes on to be placed, unbound is given back.
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val waiting = leftover ?: return
        leftover = null
        if (graph.pendingWidget.value != waiting) return
        val bound = graph.widgets.info(waiting.widgetId) != null
        state.widgets.onBindResult(ActivityResult(if (bound) RESULT_OK else RESULT_CANCELED, null))
    }

    override fun onStart() {
        super.onStart()
        graph.widgets.start()
    }

    override fun onResume() {
        super.onResume()
        away = false
        // Here and not sooner: a new intent, which comes before this, closes whatever is open.
        if (graph.widgetsAsked) {
            graph.widgetsAsked = false
            if (graph.device.value.onboarded) state.openWidgetPicker()
        }
        graph.account.onHomeShown()
        graph.breaks.start()
    }

    override fun onStop() {
        super.onStop()
        away = true
        state.drag.cancel()
        graph.widgets.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        state.phone.release()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val home = intent.hasCategory(Intent.CATEGORY_HOME) || intent.hasCategory(Intent.CATEGORY_LAUNCHER)
        if (home && graph.device.value.onboarded) {
            state.onHomePressed(toFirstPage = !away)
        }
    }

    // Widget setup screens are opened by AppWidgetHost, which only supports the old result callback.
    @Deprecated("Needed for AppWidgetHost")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == BIND_REQUEST || requestCode == WidgetPlacer.SETUP_REQUEST) leftover = null
        if (requestCode == BIND_REQUEST) state.widgets.onBindResult(ActivityResult(resultCode, data))
        if (requestCode == WidgetPlacer.SETUP_REQUEST) state.widgets.onConfigureResult(resultCode)
    }

    private companion object {
        /** Beside [WidgetPlacer]'s own codes. */
        const val BIND_REQUEST = 7003
    }
}
