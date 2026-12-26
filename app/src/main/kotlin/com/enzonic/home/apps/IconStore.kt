package com.enzonic.home.apps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import com.enzonic.home.graph
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.IconShape
import com.enzonic.home.model.ShortcutItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** How icons are drawn. [tint] is set for themed icons: tile colour and glyph colour. */
data class IconLook(val shape: IconShape, val tint: Pair<Int, Int>? = null)

/** Draws and caches app icons in one shape, so every app matches whatever its developer shipped. */
class IconStore(private val context: Context, private val apps: AppRepository, scope: CoroutineScope) {
    private val sizePx = (60 * context.resources.displayMetrics.density).toInt()
    private val density = context.resources.displayMetrics.densityDpi
    private val cache = object : LruCache<Any, ImageBitmap>(48 * 1024) {
        override fun sizeOf(key: Any, value: ImageBitmap) = value.width * value.height * 4 / 1024
    }
    private val colours = ConcurrentHashMap<CacheKey, Int>()

    /** Icons that show the day of the month, to be drawn again tomorrow. */
    private val dated = ConcurrentHashMap.newKeySet<CacheKey>()

    private val _version = MutableStateFlow(0)

    /** Goes up when cached icons were dropped and should be loaded again. */
    val version: StateFlow<Int> = _version.asStateFlow()

    // The graph holds this store, so it is only read from coroutines and calls made after it is built.
    private val graph get() = context.graph

    init {
        scope.launch {
            apps.changed.collect { changed ->
                // A pack that was updated or removed changes icons of every app, not only its own.
                if (graph.iconPacks.forget(changed.pkg)) evict { true } else evict { it.pkg == changed.pkg }
            }
        }
        scope.launch {
            graph.appearance.state.map { it.iconPack }.distinctUntilChanged().drop(1).collect {
                graph.iconPacks.forget()
                evict { true }
            }
        }
        scope.launch {
            graph.appStyles.state
                .map { styles -> styles.entries.mapValues { it.value.copy(name = null) }.filterValues { it.hasIcon } }
                .distinctUntilChanged()
                .drop(1)
                .collect { _version.update { it + 1 } }
        }
        val days = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (dated.isEmpty()) return
                val old = dated.toSet()
                dated.clear()
                evict { it in old }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, days, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** Everything that decides what a cached picture looks like. */
    private data class CacheKey(val pkg: String, val id: Any, val look: IconLook, val pack: String? = null, val own: OwnStyle? = null)

    /** A drawable and how it should meet the icon shape. */
    private class Art(val icon: Drawable, val fit: Fit)

    private enum class Fit {
        /** An app's own icon: cut to the shape, themed when asked. */
        APP,

        /** A pack's icon keeps the outline its author gave it. */
        KEEP,

        /** A picture the owner chose fills the shape. */
        FILL,
    }

    private fun evict(which: (CacheKey) -> Boolean) {
        cache.snapshot().keys.filterIsInstance<CacheKey>().filter(which).forEach {
            cache.remove(it)
        }
        // Also for icons that have left the cache.
        colours.keys.removeIf(which)
        _version.update { it + 1 }
    }

    private fun ownIcon(id: String): OwnStyle? = graph.appStyles.of(id)?.takeIf { it.hasIcon }?.copy(name = null)

    private fun keyOf(key: AppKey, look: IconLook) =
        CacheKey(key.pkg, key, look, graph.appearance.value.iconPack, ownIcon(key.toString()))

    private fun keyOf(item: ShortcutItem, look: IconLook) = CacheKey(item.pkg, item.shortcutId, look, own = ownIcon(item.id))

    private fun keyOf(id: String, look: IconLook, own: OwnStyle) = CacheKey(own.pack.orEmpty(), "own $id", look, own = own)

    fun cached(key: AppKey, look: IconLook): ImageBitmap? = cache.get(keyOf(key, look))

    suspend fun load(app: AppInfo, look: IconLook): ImageBitmap? {
        val key = keyOf(app.key, look)
        return load(key, app.user) {
            key.own?.let(::ownArt)
                ?: key.pack?.let { packArt(it, app, key) }
                ?: app.activity.getIcon(density)?.let { Art(it, Fit.APP) }
        }
    }

    fun cached(item: ShortcutItem, look: IconLook): ImageBitmap? = cache.get(keyOf(item, look))

    suspend fun load(item: ShortcutItem, look: IconLook): ImageBitmap? {
        val key = keyOf(item, look)
        return load(key, null) {
            key.own?.let(::ownArt) ?: apps.pinned(item)?.let { apps.shortcutIcon(it, density) }?.let { Art(it, Fit.APP) }
        }
    }

    fun cachedOverride(id: String, look: IconLook = IconLook(IconShape.NONE)): ImageBitmap? =
        ownIcon(id)?.let { cache.get(keyOf(id, look, it)) }

    /** The icon the owner chose for a folder or item, or null when there is none or it is gone. */
    suspend fun loadOverride(id: String, look: IconLook = IconLook(IconShape.NONE)): ImageBitmap? {
        val own = ownIcon(id) ?: return null
        return load(keyOf(id, look, own), null) { ownArt(own) }
    }

    /** One picture of a pack as the pack drew it, for browsing. */
    suspend fun loadPackIcon(pack: String, name: String): ImageBitmap? =
        load(CacheKey(pack, "pack $name", IconLook(IconShape.NONE)), null) {
            graph.iconPacks.open(pack)?.drawable(name, density)?.let { Art(it, Fit.KEEP) }
        }

    /** The colour of an icon that has been loaded, or null. */
    fun dominantColour(key: AppKey, look: IconLook): Int? {
        val cacheKey = keyOf(key, look)
        colours[cacheKey]?.let { return it }
        val icon = cache.get(cacheKey) ?: return null
        val small = Bitmap.createScaledBitmap(icon.asAndroidBitmap(), SAMPLE, SAMPLE, true)
        val pixels = IntArray(SAMPLE * SAMPLE)
        small.getPixels(pixels, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE)
        return dominantColour(pixels)?.also { colours[cacheKey] = it }
    }

    /** Like [dominantColour], loading the icon first when needed. */
    suspend fun loadDominantColour(app: AppInfo, look: IconLook): Int? =
        load(app, look)?.let { withContext(Dispatchers.Default) { dominantColour(app.key, look) } }

    private fun ownArt(own: OwnStyle): Art? {
        own.picture?.let { name ->
            val bitmap = BitmapFactory.decodeFile(graph.appStyles.pictureFile(name).path) ?: return null
            return Art(BitmapDrawable(context.resources, bitmap), Fit.FILL)
        }
        val pack = own.pack ?: return null
        return own.drawable?.let { graph.iconPacks.open(pack)?.drawable(it, density) }?.let { Art(it, Fit.KEEP) }
    }

    /** What the pack has for [app]: today's calendar page, its own icon, or the app's icon put on the pack's background. */
    private fun packArt(packName: String, app: AppInfo, key: CacheKey): Art? {
        val pack = graph.iconPacks.open(packName) ?: return null
        val filter = pack.filter
        val component = "${app.key.pkg}/${app.key.cls}"
        filter.calendars[component]?.let { prefix ->
            pack.drawable(prefix + LocalDate.now().dayOfMonth, density)?.let {
                dated.add(key)
                return Art(it, Fit.KEEP)
            }
        }
        filter.icons[component]?.let { name -> pack.drawable(name, density)?.let { return Art(it, Fit.KEEP) } }
        if (!filter.dresses) return null

        fun pick(names: List<String>) =
            names.takeIf { it.isNotEmpty() }?.let { pack.drawable(it[Math.floorMod(component.hashCode(), it.size)], density) }
        val back = pick(filter.backs)
        val mask = pick(filter.masks)
        val upon = pick(filter.upons)
        if (back == null && mask == null && upon == null) return null
        val own = app.activity.getIcon(density) ?: return null

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val inner = (sizePx * filter.scale).toInt()
        val start = (sizePx - inner) / 2
        own.setBounds(start, start, start + inner, start + inner)
        own.draw(canvas)
        fun lay(layer: Drawable, mode: PorterDuff.Mode) {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(mode) }
            canvas.drawBitmap(whole(layer), 0f, 0f, paint)
        }
        mask?.let { lay(it, PorterDuff.Mode.DST_OUT) }
        back?.let { lay(it, PorterDuff.Mode.DST_OVER) }
        upon?.let { lay(it, PorterDuff.Mode.SRC_OVER) }
        return Art(BitmapDrawable(context.resources, bitmap), Fit.KEEP)
    }

    private fun whole(icon: Drawable): Bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).also {
        icon.setBounds(0, 0, sizePx, sizePx)
        icon.draw(Canvas(it))
    }

    /** [user] other than the owner's gets Android's badge for their profile. */
    private suspend fun load(key: CacheKey, user: UserHandle?, source: () -> Art?): ImageBitmap? = withContext(Dispatchers.IO) {
        cache.get(key) ?: runCatching {
            source()?.let { art ->
                var bitmap = draw(art, key.look)
                if (user != null && user != Process.myUserHandle()) {
                    bitmap = whole(context.packageManager.getUserBadgedIcon(BitmapDrawable(context.resources, bitmap), user))
                }
                bitmap.asImageBitmap()
            }
        }.getOrNull()?.also { cache.put(key, it) }
    }

    private fun draw(art: Art, look: IconLook): Bitmap {
        val icon = art.icon
        return when {
            art.fit == Fit.FILL -> if (look.shape == IconShape.NONE) whole(icon) else cut(look.shape) { canvas ->
                icon.setBounds(0, 0, sizePx, sizePx)
                icon.draw(canvas)
            }
            // Some packs ship adaptive icons, which have no outline of their own.
            art.fit == Fit.KEEP && icon !is AdaptiveIconDrawable -> whole(icon)
            else -> drawApp(icon, if (art.fit == Fit.KEEP) look.copy(tint = null) else look)
        }
    }

    private fun drawApp(icon: Drawable, look: IconLook): Bitmap {
        val mono = if (look.tint != null && Build.VERSION.SDK_INT >= 33) (icon as? AdaptiveIconDrawable)?.monochrome else null

        // With no shape, a plain icon keeps its own outline and an adaptive one gets the phone's.
        if (look.shape == IconShape.NONE && mono == null) return whole(icon)

        return cut(look.shape) { canvas ->
            when {
                mono != null -> {
                    canvas.drawColor(look.tint!!.first)
                    mono.mutate().setTint(look.tint.second)
                    mono.drawLayer(canvas)
                }
                icon is AdaptiveIconDrawable -> {
                    icon.background?.drawLayer(canvas)
                    icon.foreground?.drawLayer(canvas)
                }
                else -> {
                    canvas.drawColor(look.tint?.first ?: 0xFFF4F4F5.toInt())
                    val inset = (sizePx * 0.16f).toInt()
                    icon.setBounds(inset, inset, sizePx - inset, sizePx - inset)
                    icon.draw(canvas)
                }
            }
        }
    }

    /** Clipping a canvas has hard edges, so draw through a layer and cut the shape with an antialiased mask. */
    private fun cut(shape: IconShape, content: (Canvas) -> Unit): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val size = sizePx.toFloat()
        val layer = canvas.saveLayer(0f, 0f, size, size, null)
        content(canvas)
        val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        val maskLayer = canvas.saveLayer(0f, 0f, size, size, mask)
        canvas.drawPath(shapePath(shape, size), Paint(Paint.ANTI_ALIAS_FLAG))
        canvas.restoreToCount(maskLayer)
        canvas.restoreToCount(layer)
        return bitmap
    }

    /** Adaptive layers are 108 units wide, of which the middle 72 show. */
    private fun Drawable.drawLayer(canvas: Canvas) {
        val overflow = sizePx / 4
        setBounds(-overflow, -overflow, sizePx + overflow, sizePx + overflow)
        draw(canvas)
    }

    companion object {
        private const val SAMPLE = 24

        fun shapePath(shape: IconShape, size: Float): Path = Path().apply {
            when (shape) {
                IconShape.CIRCLE, IconShape.NONE -> addOval(0f, 0f, size, size, Path.Direction.CW)
                IconShape.ROUNDED -> addRoundRect(0f, 0f, size, size, size * 0.24f, size * 0.24f, Path.Direction.CW)
                IconShape.SQUARE -> addRoundRect(0f, 0f, size, size, size * 0.08f, size * 0.08f, Path.Direction.CW)
                IconShape.TEARDROP -> {
                    val round = size / 2
                    val tip = size * 0.12f
                    val corners = floatArrayOf(round, round, round, round, tip, tip, round, round)
                    addRoundRect(0f, 0f, size, size, corners, Path.Direction.CW)
                }
                IconShape.SQUIRCLE -> {
                    val r = size / 2
                    for (step in 0 until 180) {
                        val t = step * Math.PI / 90
                        val x = r + r * sign(cos(t)).toFloat() * abs(cos(t)).pow(0.5).toFloat()
                        val y = r + r * sign(sin(t)).toFloat() * abs(sin(t)).pow(0.5).toFloat()
                        if (step == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }
            }
        }
    }
}
