package com.enzonic.home.settings

import com.enzonic.home.feed.FeedLists
import com.enzonic.home.feed.Note
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import java.io.File
import java.io.IOException
import javax.xml.parsers.DocumentBuilderFactory

class BackupRestoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun aRetryKeepsTheCopyFromBeforeTheFirstRestore() {
        val mine = FeedLists(notes = listOf(Note("n", "Mine")))
        val half = FeedLists(notes = listOf(Note("f", "Written since")))
        val first = UndoCopy(lists = mine, stores = mapOf("search" to null), pictures = mapOf("a.png" to "old"))
        val now = UndoCopy(
            lists = half,
            font = FontCopy("font"),
            stores = mapOf("search" to "half", "digest" to "now"),
            pictures = mapOf("a.png" to "half", "b.png" to null),
        )
        val kept = now.yieldingTo(first)
        assertEquals(listOf("Mine", "Written since"), kept.lists?.notes?.map { it.text })
        assertEquals(FontCopy("font"), kept.font)
        assertEquals(mapOf("search" to null, "digest" to "now"), kept.stores)
        assertEquals(mapOf("a.png" to "old", "b.png" to null), kept.pictures)
    }

    @Test fun aNoteEditedAfterAnUnfinishedRestoreKeepsTheEdit() {
        val before = UndoCopy(lists = FeedLists(notes = listOf(Note("a", "Old", 1), Note("b", "Mine", 5))))
        val now = UndoCopy(lists = FeedLists(notes = listOf(Note("a", "Edited", 9), Note("b", "From the file", 2))))
        assertEquals(listOf("Edited", "Mine"), now.yieldingTo(before).lists?.notes?.map { it.text })
    }

    @Test fun onlyStepsThatFailedAreLeftToPutBack() {
        val steps = Steps()
        var last = false
        steps.step(UndoCopy(pictures = mapOf("a.png" to "a"))) {}
        steps.step(UndoCopy(pictures = mapOf("b.png" to "b"))) { throw IOException("full") }
        steps.step(UndoCopy(stores = mapOf("search" to null))) { throw IOException("full") }
        steps.step(UndoCopy(lists = FeedLists())) { last = true }
        assertEquals(UndoCopy(stores = mapOf("search" to null), pictures = mapOf("b.png" to "b")), steps.left)
        assertEquals(true, last)
    }

    @Test fun stagedFilesLeaveTheirTargetsAloneUntilMoved() {
        val target = folder.newFile("one.png").apply { writeText("old") }
        val added = File(folder.root, "icons/two.png")
        val staged = stageFiles(File(folder.root, "temp"), mapOf(target to "new".toByteArray(), added to "two".toByteArray()))
        assertEquals("old", target.readText())
        assertFalse(added.exists())
        staged.forEach { (file, to) -> replaceFile(file, to) }
        assertEquals("new", target.readText())
        assertEquals("two", added.readText())
    }

    @Test fun androidBackupLeavesOutTheFontAndTheChosenApps() {
        val wanted = listOf("home/fonts", "home/headphones.json", "home/headphones.json.tmp", "home/headphones.json.bad")
        val files = mapOf(
            "backup_rules" to listOf("full-backup-content"),
            "data_extraction_rules" to listOf("cloud-backup", "device-transfer"),
        )
        for ((file, sections) in files) {
            // Unit tests run in the app module's folder.
            val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$file.xml"))
            for (section in sections) {
                val rules = (xml.getElementsByTagName(section).item(0) as Element).getElementsByTagName("exclude")
                val paths = (0 until rules.length).map { (rules.item(it) as Element).getAttribute("path") }
                assertEquals("$section of $file", emptyList<String>(), wanted - paths.toSet())
            }
        }
    }
}
