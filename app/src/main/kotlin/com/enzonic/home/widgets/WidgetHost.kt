package com.enzonic.home.widgets

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.RemoteViews
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.enzonic.home.graph
import com.enzonic.home.model.WidgetItem
import kotlin.math.abs
import kotlin.math.ceil

private const val HOST_ID = 0x454E5A

/** A widget's view that says when all Android could draw of it was its own error text. */
class HostedWidgetView(context: Context) : AppWidgetHostView(context) {
    var failed by mutableStateOf(false)
        private set

    /** Whether what holds this widget has a use for a drag that scrolls forwards (1) or backwards (-1). */
    var wantsDrag: (Int) -> Boolean = { false }
    private var finger = 0
    private var startX = 0f
    private var startY = 0f
    private var movedX = 0f
    private var movedY = 0f

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> follow(event, 0)
            // The finger being followed is lifted while another stays down: the drag goes on from that one.
            MotionEvent.ACTION_POINTER_UP -> if (event.getPointerId(event.actionIndex) == finger) {
                follow(event, if (event.actionIndex == 0) 1 else 0)
            }
        }
        val at = event.findPointerIndex(finger)
        if (at >= 0) {
            movedX = event.getX(at) - startX
            movedY = event.getY(at) - startY
        }
        return super.dispatchTouchEvent(event)
    }

    private fun follow(event: MotionEvent, index: Int) {
        finger = event.getPointerId(index)
        startX = event.getX(index)
        startY = event.getY(index)
    }

    // A list in a widget claims each drag along it, also one it is already at the end for. A stack could then never
    // be turned away from a widget that is all list. Anything else that claims a drag, like a pile of cards, keeps it.
    override fun requestDisallowInterceptTouchEvent(disallow: Boolean) {
        val way = if (movedY < 0f) 1 else -1
        if (disallow && abs(movedY) > abs(movedX) && wantsDrag(way) && listAt(this, startX, startY)?.canScrollList(way) == false) return
        super.requestDisallowInterceptTouchEvent(disallow)
    }

    /** The list or grid at [x], [y] in [view]. */
    private fun listAt(view: View, x: Float, y: Float): AbsListView? {
        if (view is AbsListView) return view
        if (view !is ViewGroup) return null
        return (view.childCount - 1 downTo 0).firstNotNullOfOrNull { index ->
            val child = view.getChildAt(index)
            val inX = x + view.scrollX - child.x
            val inY = y + view.scrollY - child.y
            val hit = child.visibility == VISIBLE && inX >= 0 && inX < child.width && inY >= 0 && inY < child.height
            if (hit) listAt(child, inX, inY) else null
        }
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        failed = false // Set again during the update if this one can't be drawn either.
        super.updateAppWidget(remoteViews)
    }

    override fun getErrorView(): View {
        failed = true
        return super.getErrorView()
    }

    // Android catches what goes wrong while applying a widget, not while measuring or drawing it. Uncaught, that
    // would close Home, and again each time it opens.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        try {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        } catch (e: RuntimeException) {
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
            broke(e)
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        try {
            super.onLayout(changed, left, top, right, bottom)
        } catch (e: RuntimeException) {
            broke(e)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        val saved = canvas.saveCount
        try {
            super.dispatchDraw(canvas)
        } catch (e: RuntimeException) {
            canvas.restoreToCount(saved)
            broke(e)
        }
    }

    private fun broke(e: RuntimeException) {
        Log.w("WidgetHost", "Widget $appWidgetId can't be shown", e)
        post { failed = true } // Not in the middle of the pass that is drawing it.
    }
}

/** Android widgets: which exist, binding one to this phone, and the live views. */
class WidgetHost(private val context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    private val host = object : AppWidgetHost(context, HOST_ID) {
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
            HostedWidgetView(context)
    }

    fun start() {
        // A widget app that sends an oversized update can make this throw; Home must still open.
        runCatching { host.startListening() }.onFailure { Log.w("WidgetHost", "Widgets are not updating", it) }
    }

    fun stop() {
        runCatching { host.stopListening() }
    }

    fun providers(): List<AppWidgetProviderInfo> =
        runCatching { context.getSystemService(android.os.UserManager::class.java).userProfiles.filterNot(context.graph.apps::inPrivateSpace) }
            .getOrDefault(emptyList())
        .flatMap { runCatching { manager.getInstalledProvidersForProfile(it) }.getOrDefault(emptyList()) }
        .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }

    fun info(widgetId: Int): AppWidgetProviderInfo? = runCatching { manager.getAppWidgetInfo(widgetId) }.getOrNull()

    /** The one in the item's own profile; another profile's only when that profile has none. */
    fun provider(item: WidgetItem): AppWidgetProviderInfo? {
        val name = ComponentName.unflattenFromString(item.provider) ?: return null
        val found = providers().filter { it.provider == name }
        return found.firstOrNull { context.graph.apps.serial(it.profile) == item.user } ?: found.firstOrNull()
    }

    fun allocate(): Int = host.allocateAppWidgetId()

    fun release(widgetId: Int) {
        runCatching { host.deleteAppWidgetId(widgetId) }
    }

    /** Forgets widget ids that no layout item uses, left behind by a crash or an undone removal. */
    fun releaseUnused(used: Set<Int>) {
        runCatching { host.appWidgetIds.filter { it !in used }.forEach(host::deleteAppWidgetId) }
    }

    fun bind(widgetId: Int, info: AppWidgetProviderInfo): Boolean =
        runCatching { manager.bindAppWidgetIdIfAllowed(widgetId, info.profile, info.provider, null) }.getOrDefault(false)

    /** Android's own "allow Home to create widgets?" question. */
    fun bindIntent(widgetId: Int, info: AppWidgetProviderInfo): Intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)

    fun needsSetup(info: AppWidgetProviderInfo): Boolean = info.configure != null &&
        info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL == 0

    fun configure(activity: Activity, widgetId: Int, requestCode: Int): Boolean = runCatching {
        // The setup screen is the widget app's, opened through an intent it made: Home has to lend it the right to.
        val options = ActivityOptions.makeBasic()
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
        } else if (android.os.Build.VERSION.SDK_INT >= 34) {
            @Suppress("DEPRECATION")
            options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }
        host.startAppWidgetConfigureActivityForResult(activity, widgetId, 0, requestCode, options.toBundle())
    }.onFailure { Log.w("WidgetHost", "Setup screen of widget $widgetId failed", it) }.isSuccess

    fun createView(activity: Context, widgetId: Int, info: AppWidgetProviderInfo): AppWidgetHostView =
        host.createView(activity, widgetId, info)

    /** Default size in grid cells: what the widget asks for, or more where the cells are too small for its minimum. */
    fun span(info: AppWidgetProviderInfo, cellWidthPx: Float, cellHeightPx: Float): Pair<Int, Int> {
        val wide = ceil(info.minWidth / cellWidthPx).toInt().coerceAtLeast(1)
        val tall = ceil(info.minHeight / cellHeightPx).toInt().coerceAtLeast(1)
        if (android.os.Build.VERSION.SDK_INT < 31) return wide to tall
        return maxOf(wide, info.targetCellWidth) to maxOf(tall, info.targetCellHeight)
    }

    fun setSize(view: AppWidgetHostView, widthDp: Float, heightDp: Float) {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                view.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp)))
            } else {
                @Suppress("DEPRECATION")
                view.updateAppWidgetSize(null, widthDp.toInt(), heightDp.toInt(), widthDp.toInt(), heightDp.toInt())
            }
        }
    }
}
