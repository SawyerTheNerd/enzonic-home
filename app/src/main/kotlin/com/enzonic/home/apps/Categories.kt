package com.enzonic.home.apps

import android.content.pm.ApplicationInfo
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.newId

/** What "Sort into folders" needs to know about an app. */
data class Candidate(val key: AppKey, val category: Int)

/** One folder of the plan. [existing] is the id of a folder of that name that the apps would join. */
data class PlannedFolder(val name: String, val apps: List<AppKey>, val existing: String? = null)

/** Sorts apps into folders from what Android says about them and a short list of well-known apps. All on this phone. */
object Categories {
    private const val SOCIAL = "Social"
    private const val MUSIC = "Music and audio"
    private const val VIDEO = "Video"
    private const val PHOTOS = "Photos"
    private const val GAMES = "Games"
    private const val NEWS = "News"
    private const val TRAVEL = "Maps and travel"
    private const val WORK = "Work"
    private const val SHOPPING = "Shopping"
    private const val MONEY = "Money"

    /** Apps that don't say what they are, or say something unhelpful. */
    private val known: Map<String, String> = buildMap {
        fun folder(name: String, vararg packages: String) = packages.forEach { put(it, name) }
        folder(
            SOCIAL,
            "com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.instagram.android",
            "com.facebook.katana", "com.facebook.orca", "com.snapchat.android", "com.discord", "com.reddit.frontpage",
            "com.twitter.android", "com.pinterest",
        )
        folder(
            MUSIC,
            "com.spotify.music", "com.apple.android.music", "com.soundcloud.android", "com.google.android.apps.youtube.music",
            "deezer.android.app", "com.amazon.mp3", "com.audible.application",
        )
        folder(
            VIDEO,
            "com.google.android.youtube", "com.netflix.mediaclient", "com.disney.disneyplus", "com.amazon.avod.thirdpartyclient",
            "tv.twitch.android.app", "org.videolan.vlc", "com.plexapp.android", "com.zhiliaoapp.musically",
        )
        folder(PHOTOS, "com.google.android.apps.photos", "com.google.android.GoogleCamera", "com.adobe.lrmobile")
        folder(TRAVEL, "com.google.android.apps.maps", "com.waze", "com.ubercab", "com.airbnb.android", "com.booking")
        folder(
            WORK,
            "com.google.android.gm", "com.microsoft.office.outlook", "com.Slack", "com.microsoft.teams", "us.zoom.videomeetings",
            "com.google.android.calendar", "com.google.android.apps.docs", "com.google.android.keep", "notion.id",
            "com.linkedin.android",
        )
        folder(SHOPPING, "com.amazon.mShop.android.shopping", "com.ebay.mobile", "com.etsy.android", "com.zzkko")
        folder(MONEY, "com.paypal.android.p2pmobile", "com.revolut.revolut", "com.venmo", "com.squareup.cash")
    }

    /** The folder an app belongs in, or null when nothing is known about it. */
    fun folderFor(pkg: String, category: Int): String? = known[pkg] ?: when (category) {
        ApplicationInfo.CATEGORY_GAME -> GAMES
        ApplicationInfo.CATEGORY_AUDIO -> MUSIC
        ApplicationInfo.CATEGORY_VIDEO -> VIDEO
        ApplicationInfo.CATEGORY_IMAGE -> PHOTOS
        ApplicationInfo.CATEGORY_SOCIAL -> SOCIAL
        ApplicationInfo.CATEGORY_NEWS -> NEWS
        ApplicationInfo.CATEGORY_MAPS -> TRAVEL
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> WORK
        else -> null
    }

    /**
     * What sorting would do. Apps already in a folder stay where they are, and a new folder needs two apps or more, so
     * running it twice changes nothing the second time.
     */
    fun plan(apps: List<Candidate>, folders: List<AppGroup>, installed: Set<AppKey>): List<PlannedFolder> = apps
        .filter { app -> folders.none { it.holds(app.key, installed) } }
        .mapNotNull { app -> folderFor(app.key.pkg, app.category)?.let { it to app.key } }
        .groupBy({ it.first }, { it.second })
        .mapNotNull { (name, keys) ->
            val existing = folders.firstOrNull { it.name.equals(name, ignoreCase = true) }
            if (existing == null && keys.size < 2) null else PlannedFolder(name, keys, existing?.id)
        }
        .sortedBy { it.name }

    fun apply(data: GroupsData, plan: List<PlannedFolder>, id: () -> String = { newId() }): GroupsData =
        plan.fold(data) { now, planned ->
            val into = planned.existing?.let { now.find(GroupKind.FOLDER, it) }
            if (into == null) now.add(GroupKind.FOLDER, AppGroup(id(), planned.name, planned.apps))
            else now.copy(folders = now.folders.map { if (it.id == into.id) it.copy(apps = it.apps + planned.apps) else it })
        }
}
