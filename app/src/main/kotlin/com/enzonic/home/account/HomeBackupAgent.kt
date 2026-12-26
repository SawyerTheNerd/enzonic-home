package com.enzonic.home.account

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.os.ParcelFileDescriptor
import com.enzonic.home.apps.GroupsData
import com.enzonic.home.apps.OwnStyles
import com.enzonic.home.data.HomeJson
import com.enzonic.home.focus.FocusConfig
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.Layout
import kotlinx.serialization.KSerializer
import java.io.File

private const val COPIES = "backup-copy"
private val FILTERED = listOf("layout", "appearance", "app-styles", "app-groups")

/**
 * Android's own backup and device transfer. The backup rules leave out the files that can name hidden apps (layout,
 * appearance, app names and icons, groups), so this adds copies filtered as for sync. It runs without HomeApp,
 * so it works from the files alone.
 */
class HomeBackupAgent : BackupAgent() {
    override fun onFullBackup(data: FullBackupDataOutput) {
        writeBackupCopies(filesDir)
        try {
            super.onFullBackup(data)
        } finally {
            File(filesDir, COPIES).deleteRecursively()
        }
    }

    override fun onRestoreFinished() = takeBackupCopies(filesDir)

    // Only full backup is used.
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit

    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit
}

/**
 * Writes no copy at all when the hidden apps can't be read, rather than one that may name them. Any other file that
 * can't be read is left out on its own.
 */
fun writeBackupCopies(files: File) {
    val copies = File(files, COPIES)
    copies.deleteRecursively()
    fun <T> read(name: String, serializer: KSerializer<T>): T? =
        File(files, "home/$name.json").takeIf { it.exists() }?.let { HomeJson.decodeFromString(serializer, it.readText()) }
    runCatching {
        val hidden = read("focus", FocusConfig.serializer())?.hidden.orEmpty()
        copies.mkdirs()
        fun <T> copy(name: String, serializer: KSerializer<T>, filter: (T) -> T) {
            val target = File(copies, "$name.json")
            runCatching { read(name, serializer)?.let { target.writeText(HomeJson.encodeToString(serializer, filter(it))) } }
                .onFailure { target.delete() }
        }
        copy("layout", Layout.serializer()) { syncDoc(it, Appearance(), hidden).layout }
        copy("appearance", Appearance.serializer()) { syncDoc(Layout(), it, hidden).appearance }
        copy("app-styles", OwnStyles.serializer()) { styles ->
            // An app's key is "package/class#user"; items have ids of their own, which name nothing.
            OwnStyles(styles.entries.filterKeys { key -> hidden.none { key.startsWith("${it.pkg}/") && key.endsWith("#${it.user}") } })
        }
        copy("app-groups", GroupsData.serializer()) { groups ->
            hidden.fold(groups) { all, app -> all.withoutPackage(app.pkg, app.user) }
        }
    }.onFailure { copies.deleteRecursively() }
}

/** Puts restored copies where Home reads them. */
fun takeBackupCopies(files: File) {
    val copies = File(files, COPIES)
    for (name in FILTERED) {
        val copy = File(copies, "$name.json")
        if (!copy.exists()) continue
        val target = File(files, "home/$name.json")
        target.parentFile?.mkdirs()
        copy.renameTo(target)
    }
    copies.deleteRecursively()
}
