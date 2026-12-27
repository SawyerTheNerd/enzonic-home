package com.enzonic.home.settings

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.graph
import com.enzonic.home.ui.BarIcons
import com.enzonic.home.ui.FullPage
import com.enzonic.home.ui.Jump
import com.enzonic.home.ui.LocalJump
import com.enzonic.home.ui.PageHeader
import com.enzonic.home.ui.jumpRoom
import com.enzonic.home.ui.theme.HomeTheme
import com.enzonic.home.ui.theme.LocalLook

/** The pages of Home settings. [key] is what other screens pass as [SettingsActivity.PAGE]. */
enum class SettingsPage(val key: String, val title: String, val content: @Composable (SettingsActivity) -> Unit) {
    MAIN("main", "Home settings", { MainSettings(it) }),
    LOOK("look", "Style", { LookSettings(it) }),
    WALLPAPER("wallpaper", "Wallpaper", { WallpaperSettings(it) }),
    LIST("list", "List home", { ListSettings(it) }),
    HOME("home", "Pages and grid", { HomePageSettings(it) }),
    DOCK("dock", "Dock", { DockSettings(it) }),
    DRAWER("apps", "All apps", { DrawerSettings(it) }),
    FOLDERS("folders", "Folders", { FolderSettings(it) }),
    ICONS("icons", "Icons", { IconSettings(it) }),
    BADGES("badges", "Notification marks", { BadgeSettings(it) }),
    MOTION("motion", "Motion", { MotionSettings(it) }),
    ATTENTION("attention", "Breaks and batches", { AttentionSettings(it) }),
    BACKUP("backup", "Backup file", { BackupSettings(it) }),
    GESTURES("gestures", "Gestures", { GestureSettings(it) }),
    SEARCH("search", "Search", { SearchSettings(it) }),
    FEED("feed", "Daily feed", { FeedSettings(it) }),
    NOTIFICATIONS("notifications", "Notifications and media", { NotificationSettings(it) }),
    FOCUS("focus", "Focus and privacy", { FocusSettings(it) }),
    ACCOUNT("account", "Enzonic account", { AccountSettings(it) }),
    ABOUT("about", "About", { AboutSettings(it) }),
}

class SettingsActivity : ComponentActivity() {
    private val stack = mutableStateListOf(SettingsPage.MAIN)

    /** What is typed in the search field of the first page. Kept here, so it is still there after a look at a result. */
    var query by mutableStateOf("")

    /** The way to the row that was picked in the search, until the page has shown it. */
    private var jump by mutableStateOf<Jump?>(null)

    /** Goes up each time a page is asked for from elsewhere, which starts afresh and not where that page was left. */
    private var visit by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Rows stop above the buttons, so the pale strip Android would add behind them has nothing to separate. A style that
        // follows the phone brings the strip back whenever Android hands out the configuration again; this one doesn't.
        // [BarIcons] sets the colour of the buttons.
        enableEdgeToEdge(navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        val saved = savedInstanceState?.getStringArray(STACK)?.mapNotNull(::pageOf)
        if (saved.isNullOrEmpty()) show(intent) else reset(saved)
        query = savedInstanceState?.getString(QUERY).orEmpty()
        visit = savedInstanceState?.getInt(VISIT) ?: 0
        setContent {
            val appearance by graph.appearance.state.collectAsStateWithLifecycle()
            HomeTheme(appearance) {
                BarIcons(dark = !LocalLook.current.dark)
                BackHandler(stack.size > 1) {
                    jump = null
                    stack.removeAt(stack.lastIndex)
                }
                val pages = key(visit) { rememberSaveableStateHolder() }
                val page = stack.last()
                val room = jumpRoom()
                LaunchedEffect(jump) {
                    jump?.run(room)
                    jump = null
                }
                FullPage {
                    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
                        PageHeader(page.title, { onBackPressedDispatcher.onBackPressed() })
                        key(visit, page) {
                            pages.SaveableStateProvider(page) {
                                // Padded outside the scroll, so rows are never drawn behind the navigation buttons.
                                Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                                    CompositionLocalProvider(LocalJump provides jump) { page.content(this@SettingsActivity) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        show(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArray(STACK, stack.map { it.key }.toTypedArray())
        outState.putString(QUERY, query)
        outState.putInt(VISIT, visit)
    }

    /** [stops] are the titles of the rows to look for on the page, best first. */
    fun open(page: SettingsPage, stops: List<String> = emptyList()) {
        jump = if (stops.isEmpty()) null else Jump(stops)
        stack += page
    }

    /** A page opened from elsewhere goes straight back there. */
    private fun show(intent: Intent) {
        query = ""
        jump = null
        visit++
        reset(listOf(pageOf(intent.getStringExtra(PAGE)) ?: SettingsPage.MAIN))
    }

    private fun reset(pages: List<SettingsPage>) {
        stack.clear()
        stack += pages
    }

    private fun pageOf(key: String?) = SettingsPage.entries.firstOrNull { it.key == key }

    companion object {
        const val PAGE = "page"

        /**
         * Opens settings beside Home and not on top of it: Android closes what is on top of Home each time Home is
         * shown, and with it a sign-in that waits for a code from another app. Asked for without a [page], settings
         * that are still open come back as they were left, and so does a sign-in when its own page is asked for.
         */
        fun start(activity: Activity, page: String?) {
            val own = ComponentName(activity, SettingsActivity::class.java)
            val open = runCatching {
                activity.getSystemService(ActivityManager::class.java).appTasks.firstOrNull { it.taskInfo?.baseIntent?.component == own }
            }.getOrNull()
            // Without a top it was closed and only its card in Recents is left, which would reopen at the page it began with.
            val top = open?.taskInfo?.topActivity
            if (open != null && top != null) {
                val signingIn = page == SettingsPage.ACCOUNT.key && top != own && activity.graph.account.waitsForBrowser()
                if ((page == null || signingIn) && runCatching { open.moveToFront() }.isSuccess) return
            }
            activity.startActivity(
                Intent(activity, SettingsActivity::class.java)
                    .putExtra(PAGE, page)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }

        private const val STACK = "stack"
        private const val QUERY = "query"
        private const val VISIT = "visit"
    }
}
