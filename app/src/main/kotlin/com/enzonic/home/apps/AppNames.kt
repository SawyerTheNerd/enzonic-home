package com.enzonic.home.apps

import com.enzonic.home.model.AppKey

// The last name each app went by, keyed by AppKey.toString(), so that an icon still reads properly while its app is
// disabled or has no launcher entry for a while.

/** [kept] with the names of the apps listed now. A name that is only the package says nothing, so it replaces none. */
internal fun keptNames(kept: Map<String, String>, found: List<Pair<AppKey, String>>): Map<String, String> =
    kept + found.filter { (key, name) -> name != key.pkg }.associate { (key, name) -> key.toString() to name }

/** Falls back to another entry of the same app and profile, since an update can rename the launcher activity. */
internal fun lastName(names: Map<String, String>, key: AppKey): String? =
    names[key.toString()] ?: names.entries.firstOrNull { it.key.belongsTo(key.pkg, key.user) }?.value

internal fun withoutNames(names: Map<String, String>, pkg: String, user: Long): Map<String, String> =
    names.filterKeys { !it.belongsTo(pkg, user) }

private fun String.belongsTo(pkg: String, user: Long) = startsWith("$pkg/") && endsWith("#$user")
