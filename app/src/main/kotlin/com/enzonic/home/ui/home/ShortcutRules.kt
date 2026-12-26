package com.enzonic.home.ui.home

import com.enzonic.home.focus.covers
import com.enzonic.home.model.AppKey

/**
 * Whether a shortcut's name may be shown without unlocking. Those an app declares in its manifest are the same for
 * everyone; the rest can name people and conversations.
 */
internal fun mayName(inManifest: Boolean, locked: Collection<AppKey>, pkg: String, user: Long): Boolean =
    inManifest || !locked.covers(AppKey(pkg, "", user))
