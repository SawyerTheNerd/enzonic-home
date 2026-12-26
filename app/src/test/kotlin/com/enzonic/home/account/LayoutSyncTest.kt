package com.enzonic.home.account

import com.enzonic.home.model.Action
import com.enzonic.home.model.AppKey
import com.enzonic.home.model.Appearance
import com.enzonic.home.model.GestureAction
import com.enzonic.home.model.Gestures
import com.enzonic.home.model.Layout
import com.enzonic.home.model.Page
import com.enzonic.home.model.Placed
import com.enzonic.home.model.WidgetItem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutSyncTest {
    private val server = FakeServer()
    private val rig = Rig(server).apply { signIn() }
    private var phone = SyncDoc(layout = sampleLayout(), appearance = Appearance())
    private var hidden = emptySet<AppKey>()
    /** Runs once, just before a layout is applied: an edit at the worst moment. */
    private var beforeSwap: (() -> Unit)? = null
    /** No room left: the layout changes on screen, but not on disk. */
    private var full = false
    private fun flush() {
        if (full) throw PhoneFull()
    }

    private val sync = LayoutSync(
        rig.session, rig.file,
        LocalHome({ phone }, { hidden }, { expected, next ->
            beforeSwap?.also { beforeSwap = null }?.invoke()
            (phone == expected).also {
                if (it) {
                    phone = next
                    flush()
                }
            }
        }, ::flush),
    ) { rig.time }

    @After fun close() = server.close()

    private val other = SyncDoc(layout = Layout(pages = listOf(Page("other", listOf(Placed(app("z"), 0, 0))))), appearance = Appearance())

    private fun edit(columns: Int = 5) {
        phone = phone.copy(layout = phone.layout.copy(columns = columns))
    }

    private val state get() = rig.file.read().sync
    private val view get() = sync.view.value

    @Test fun firstSwitchOnCreatesTheCopyThenUpdatesIt() = runBlocking {
        sync.enable()
        val create = server.writes().single()
        assertEquals("/v1/sync/home-screen/phone", create.url.encodedPath)
        assertEquals("*", create.headers["If-None-Match"])
        assertTrue(create.headers["Content-Type"]!!.startsWith("application/json"))
        assertEquals("Android phone", create.headers["X-Sync-Device"])
        assertEquals(1L, state.revision)

        edit()
        sync.onLocalChange()
        assertEquals("\"1\"", server.writes().last().headers["If-Match"])
        assertEquals(2L, state.revision)
        assertEquals(phone.layout.columns, (fromPayload(server.saved!!) as Parsed.Ok).doc.layout.columns)
    }

    @Test fun aLayoutThatCantBeWrittenIsNotAgreedOn() = runBlocking {
        sync.enable()
        val old = phone
        val agreed = state
        server.save(other.encode())
        full = true
        sync.syncNow()
        assertEquals(agreed, state)
        // Shown but not written: looking again must not take it for settled either.
        sync.syncNow()
        assertEquals(agreed, state)

        // Home starts again with what was on disk. That is no edit, so the saved copy stays.
        phone = old
        full = false
        val before = server.writes().size
        sync.syncNow()
        assertEquals(before, server.writes().size)
        assertEquals(other.layout, phone.layout)
        assertEquals(2L, state.revision)
    }

    @Test fun anEditThatCantBeWrittenIsNotSent() = runBlocking {
        sync.enable()
        val old = phone
        val agreed = state
        val before = server.writes().size
        full = true
        edit()
        sync.onLocalChange()
        assertEquals(before, server.writes().size)
        assertEquals(agreed, state)
        assertEquals(null, view.message)
        sync.syncNow()
        assertTrue(view.message!!.startsWith("Couldn't save the layout on this phone."))

        // After a restart the older layout is back. It is what was agreed on, so nothing is sent.
        phone = old
        full = false
        sync.syncNow()
        assertEquals(before, server.writes().size)
        edit()
        sync.onLocalChange()
        assertEquals(2L, state.revision)
    }

    @Test fun usingOrUndoingSaysWhenThePhoneIsFull() = runBlocking {
        server.save(other.encode())
        val mine = phone
        sync.enable()
        full = true
        sync.useSaved()
        assertTrue(view.message!!.startsWith("Couldn't save the layout on this phone."))
        assertEquals(null, state.hash)
        full = false
        sync.syncNow()
        assertEquals(1L, state.revision)

        full = true
        sync.undo()
        assertTrue(view.message!!.startsWith("Couldn't save the layout on this phone."))
        assertTrue(rig.file.read().previous != null)
        full = false
        sync.undo()
        assertEquals(mine, phone)
        assertEquals(null, rig.file.read().previous)
    }

    @Test fun savedLayoutIsAskedAboutAndCanBeUsedAndUndone() = runBlocking {
        server.save(other.encode())
        val mine = phone
        sync.enable()
        val question = view.question!!
        assertEquals("2026-12-01T10:00:00Z", question.savedAt)
        assertEquals("Android phone", question.device)
        assertTrue(server.writes().isEmpty())
        assertEquals(mine, phone)

        sync.useSaved()
        assertEquals(other, phone)
        assertNull(view.question)

        // No push after a pull.
        sync.onLocalChange()
        rig.time += 16 * 60_000
        sync.onForeground()
        assertTrue(server.writes().isEmpty())

        sync.undo()
        assertEquals(mine, phone)
        assertNull(rig.file.read().previous)
    }

    @Test fun anAppHiddenSinceIsNotBroughtBack() = runBlocking {
        server.save(other.encode())
        sync.enable()
        hidden = setOf(AppKey("com.z", "com.z.Main"))
        sync.useSaved()
        assertNull(phone.layout.find("z"))

        hidden = hidden + AppKey("com.a", "com.a.Main")
        sync.undo()
        assertNull(phone.layout.find("a"))
        assertEquals(7, (phone.layout.find("w") as WidgetItem).widgetId)
    }

    @Test fun keepingThePhoneReplacesTheCopy() = runBlocking {
        server.save(other.encode())
        sync.enable()
        sync.keepPhone()
        assertEquals("\"1\"", server.writes().single().headers["If-Match"])
        assertEquals(phone.encode().replace("\"widgetId\":7", "\"widgetId\":null"), server.saved)
    }

    @Test fun aCopyThatMovedAgainIsAskedAboutAgain() = runBlocking {
        server.save(other.encode())
        sync.enable()
        server.save(other.copy(layout = other.layout.copy(rows = 7)).encode())
        sync.keepPhone()
        assertEquals(2L, view.question!!.revision)
        assertEquals(7, (fromPayload(server.saved!!) as Parsed.Ok).doc.layout.rows)
    }

    @Test fun onlyTheCopyChangedSoItIsAppliedAndWidgetsStay() = runBlocking {
        sync.enable()
        val theirs = syncDoc(phone.layout.copy(rows = 7), phone.appearance)
        server.save(theirs.encode())
        sync.syncNow()
        assertEquals(7, phone.layout.rows)
        assertEquals(7, (phone.layout.find("w") as WidgetItem).widgetId)
        assertEquals(1, server.writes().size)
        assertNotNull(rig.file.read().previous)
    }

    @Test fun bothChangedAsks() = runBlocking {
        sync.enable()
        server.save(other.encode())
        edit()
        sync.onLocalChange()
        assertNotNull(view.question)
        assertEquals(5, phone.layout.columns)
        assertEquals(1, server.writes().size)
    }

    @Test fun conflictWhileSavingIsNeverOverwritten() = runBlocking {
        sync.enable()
        server.beforePut = { server.save(other.encode()) }
        edit()
        sync.onLocalChange()
        assertNotNull(view.question)
        assertEquals(other.encode(), server.saved)
    }

    @Test fun sameContentOnBothSidesNeedsNoQuestion() = runBlocking {
        server.save(toPayload(phone.layout, phone.appearance))
        sync.enable()
        assertNull(view.question)
        assertEquals(1L, state.revision)
        assertTrue(server.writes().isEmpty())
    }

    @Test fun newerCopyIsNeverOverwritten() = runBlocking {
        sync.enable()
        server.save("""{"format":${PAYLOAD_FORMAT + 1}}""")
        edit()
        sync.onLocalChange()
        sync.syncNow()
        assertEquals("Update Home to use this layout", view.message)
        assertEquals("""{"format":${PAYLOAD_FORMAT + 1}}""", server.saved)
        assertEquals(1, server.writes().size)
    }

    @Test fun unsupportedKindStopsUntilAskedAgain() = runBlocking {
        server.kindKnown = false
        sync.enable()
        assertTrue(state.unsupported)
        val before = server.log.size
        edit()
        sync.onLocalChange()
        rig.time += 60 * 60_000
        sync.onForeground()
        assertEquals(before, server.log.size)

        server.kindKnown = true
        sync.syncNow()
        assertFalse(state.unsupported)
        assertEquals(1L, state.revision)
    }

    @Test fun aMissingRouteIsNotAvailableYet() = runBlocking {
        server.itemError = 404 to "not_found"
        sync.enable()
        assertTrue(state.unsupported)
    }

    @Test fun aFullCloudIsNotATooLargeLayout() = runBlocking {
        server.itemError = 413 to "sync_quota_exceeded"
        sync.enable()
        assertEquals("Your Enzonic cloud storage is full. Delete something from it and try again.", view.message)
    }

    @Test fun aCopyMadeAnewWithTheSameRevisionIsNoticed() = runBlocking {
        sync.enable()
        server.recreate(other.encode())
        sync.syncNow()
        assertNotNull(phone.layout.find("z"))

        // An edit here must not replace a copy this phone has not seen.
        server.recreate(other.copy(layout = other.layout.copy(rows = 7)).encode())
        edit()
        val writes = server.writes().size
        sync.onLocalChange()
        assertEquals(writes, server.writes().size)
        assertNotNull(view.question)
    }

    @Test fun aCopyMadeAnewWhileAskingIsAskedAboutAgain() = runBlocking {
        server.save(other.encode())
        sync.enable()
        server.recreate(other.copy(layout = other.layout.copy(rows = 7)).encode())
        sync.keepPhone()
        assertTrue(server.writes().isEmpty())
        assertEquals(7, view.question!!.doc.layout.rows)
    }

    @Test fun aPhoneFromBeforeTheChecksumLearnsItOnce() = runBlocking {
        sync.enable()
        rig.file.update { it.copy(sync = it.sync.copy(sha = null)) }
        sync.syncNow()
        assertNull(server.log.last().headers["If-None-Match"])
        sync.syncNow()
        assertEquals("\"1\"", server.log.last().headers["If-None-Match"])
        assertNull(view.question)
    }

    /** As saved by 0.3.0, which didn't keep the checksum. */
    private fun forgetSha() = rig.file.update { it.copy(sync = it.sync.copy(sha = null)) }

    @Test fun withoutAChecksumAHiddenAppStillLeavesTheCopy() = runBlocking {
        for (known in listOf(true, false)) {
            server.shaOn = if (known) setOf(200, 304) else emptySet()
            hidden = emptySet()
            sync.enable()
            assertTrue("com.a" in server.saved!!)
            forgetSha()
            hidden = setOf(app("a").app)
            sync.syncNow()
            assertFalse("com.a" in server.saved!!)
            // Said once, not on every look.
            val writes = server.writes().size
            sync.syncNow()
            assertEquals(writes, server.writes().size)
            sync.deleteSaved()
        }
    }

    @Test fun withoutAChecksumAnEditAndAHiddenAppAskNothing() = runBlocking {
        sync.enable()
        forgetSha()
        hidden = setOf(app("a").app)
        edit()
        sync.syncNow()
        assertNull(view.question)
        assertFalse("com.a" in server.saved!!)
        assertEquals(5, (fromPayload(server.saved!!) as Parsed.Ok).doc.layout.columns)
    }

    /** After a pull this phone keeps its own profile number for a widget, so its layout differs from the copy. */
    private suspend fun pullWithAnotherProfile(old: Boolean = true) {
        phone = phone.copy(layout = phone.layout.mapItems { if (it is WidgetItem) it.copy(user = 10) else it })
        sync.enable()
        val theirs = phone.layout.copy(rows = 7).mapItems { if (it is WidgetItem) it.copy(user = 0) else it }
        server.save(syncDoc(theirs, phone.appearance).encode())
        sync.syncNow()
        assertEquals(7, phone.layout.rows)
        assertEquals(10L, (phone.layout.find("w") as WidgetItem).user)
        if (old) forgetSha()
    }

    @Test fun withoutAChecksumUndoStillGoesBackToTheEarlierLayout() = runBlocking {
        val rows = phone.layout.rows
        pullWithAnotherProfile()
        sync.syncNow()
        assertEquals(rows, rig.file.read().previous!!.layout.rows)
        sync.undo()
        assertEquals(rows, phone.layout.rows)
    }

    @Test fun withoutAChecksumAnEditIsSentWithoutAsking() = runBlocking {
        pullWithAnotherProfile()
        edit()
        sync.onLocalChange()
        assertNull(view.question)
        assertEquals(5, (fromPayload(server.saved!!) as Parsed.Ok).doc.layout.columns)
    }

    @Test fun withoutAChecksumAPulledWidgetAHiddenAppAndAnEditAskNothing() = runBlocking {
        pullWithAnotherProfile()
        hidden = setOf(app("a").app)
        edit()
        sync.syncNow()
        assertNull(view.question)
        assertFalse("com.a" in server.saved!!)
        assertEquals(5, (fromPayload(server.saved!!) as Parsed.Ok).doc.layout.columns)
    }

    /** It is another phone's copy, whatever its number, and that phone may show the app. */
    @Test fun aCopyMadeAnewKeepsTheAppThatIsHiddenHere() = runBlocking {
        hidden = setOf(app("a").app)
        val shown = phone
        sync.enable()
        server.recreate(shown.encode())
        sync.syncNow()
        assertNull(view.question)
        assertTrue("com.a" in server.saved!!)
    }

    @Test fun withoutAChecksumAChangedCopyIsStillNoticed() = runBlocking {
        server.shaOn = emptySet()
        sync.enable()
        forgetSha()
        server.recreate(other.encode())
        edit()
        sync.onLocalChange()
        assertNotNull(view.question)
        assertEquals(other.encode(), server.saved)
    }

    @Test fun aProxyThatDropsTheChecksumFromEmptyAnswersStopsNothing() = runBlocking {
        server.shaOn = setOf(200)
        server.save(other.encode())
        sync.enable()
        assertNotNull(view.question)
        sync.keepPhone()
        assertNull(view.question)
        assertEquals(1, server.writes().size)
        edit()
        sync.onLocalChange()
        assertNull(view.question)
        assertEquals(2, server.writes().size)
    }

    private fun without(id: String) {
        phone = phone.copy(layout = phone.layout.mapItems { it.takeIf { item -> item.id != id } })
    }

    @Test fun aProxyThatDropsEveryChecksumStillAsksAboutACopyMadeAnew() = runBlocking {
        server.shaOn = emptySet()
        server.save(other.encode())
        sync.enable()
        server.recreate(other.copy(layout = other.layout.copy(rows = 7)).encode())
        sync.keepPhone()
        assertTrue(server.writes().isEmpty())
        assertEquals(7, view.question!!.doc.layout.rows)
        sync.keepPhone()
        assertEquals(1, server.writes().size)
        assertNull(view.question)
    }

    @Test fun aProxyThatDropsEveryChecksumAsksNothingAboutARemovedWidget() = runBlocking {
        server.shaOn = emptySet()
        pullWithAnotherProfile(old = false)
        without("w")
        sync.onLocalChange()
        assertNull(view.question)
        assertNull((fromPayload(server.saved!!) as Parsed.Ok).doc.layout.find("w"))
    }

    @Test fun aProxyThatDropsEveryChecksumLeavesUndoAlone() = runBlocking {
        server.shaOn = emptySet()
        val secret = AppKey("com.secret", "com.secret.Main")
        hidden = setOf(secret)
        val widget = Placed(WidgetItem("h", "com.secret/.Widget", "Secret", widgetId = 9), 0, 0, 2, 2)
        phone = SyncDoc(layout = Layout(pages = listOf(Page("p1", listOf(widget)))), appearance = Appearance())
        sync.enable()
        // The page is full now, so the widget that never left this phone gets a page of its own.
        val l = phone.layout
        val full = Placed(WidgetItem("big", "com.b/.Widget", "Big"), 0, 0, l.gridW, l.gridH)
        server.save(SyncDoc(layout = l.copy(pages = listOf(Page("p1", listOf(full)))), appearance = Appearance()).encode())
        sync.syncNow()
        assertEquals(2, phone.layout.pages.size)
        val pulled = phone
        sync.syncNow()
        sync.syncNow()
        assertEquals(pulled, phone)
        assertNull(rig.file.read().previous!!.layout.find("big"))
    }

    @Test fun anAppHiddenWhileSyncWasOffLeavesTheCopy() = runBlocking {
        sync.enable()
        sync.disable()
        hidden = setOf(app("a").app)
        assertTrue("com.a" in server.saved!!)
        sync.enable()
        assertNull(view.question)
        assertFalse("com.a" in server.saved!!)
        val writes = server.writes().size
        sync.syncNow()
        assertEquals(writes, server.writes().size)
    }

    /** Another phone still shows the app, so its icon stays there. */
    @Test fun aPullDoesNotTakeAHiddenAppFromTheOtherPhone() = runBlocking {
        hidden = setOf(app("a").app)
        val shown = phone
        sync.enable()
        server.save(shown.copy(layout = shown.layout.copy(rows = 7)).encode())
        sync.syncNow()
        assertEquals(7, phone.layout.rows)
        assertTrue("com.a" in server.saved!!)
        // Nor does the first look of a phone that is updated from 0.3.0 write or ask anything.
        forgetSha()
        val writes = server.writes().size
        sync.syncNow()
        assertEquals(writes, server.writes().size)
        assertNull(view.question)
        // An edit before that first look is sent as usual.
        forgetSha()
        edit()
        sync.syncNow()
        assertNull(view.question)
        assertEquals(writes + 1, server.writes().size)
    }

    @Test fun anAppAddedElsewhereButHiddenHereIsNotLostToAnEdit() = runBlocking {
        hidden = setOf(app("a").app)
        val shown = phone
        sync.enable()
        server.save(shown.encode())
        edit()
        sync.syncNow()
        assertNotNull(view.question)
        assertEquals(shown.encode(), server.saved)
    }

    /** The same edit on both phones, and the other one also shows the app. */
    @Test fun theSameEditOnBothPhonesKeepsTheAppThatIsHiddenHere() = runBlocking {
        hidden = setOf(app("a").app)
        sync.enable()
        edit()
        server.save(phone.encode())
        sync.syncNow()
        assertNull(view.question)
        assertTrue("com.a" in server.saved!!)
    }

    @Test fun theSameCopySavedAgainIsNoReasonToAsk() = runBlocking {
        sync.enable()
        server.save(server.saved!!)
        edit()
        sync.syncNow()
        assertNull(view.question)
        assertEquals(5, (fromPayload(server.saved!!) as Parsed.Ok).doc.layout.columns)
    }

    @Test fun turningSyncOnDoesNotTakeAnAppAnotherPhoneAddedMeanwhile() = runBlocking {
        hidden = setOf(app("a").app)
        val shown = phone
        sync.enable()
        sync.disable()
        server.save(shown.encode())
        sync.enable()
        assertNull(view.question)
        assertEquals(shown.encode(), server.saved)
        assertEquals(2L, state.revision)
        // Nor does switching it off and on once more, now that the copy has been seen.
        sync.disable()
        sync.enable()
        assertNull(view.question)
        assertEquals(shown.encode(), server.saved)
        assertEquals(2L, server.revision)
    }

    /** Switching on without a connection, and off again, forgets nothing about the copy this phone made. */
    @Test fun anAppHiddenWhileSyncWasOffLeavesTheCopyAlsoAfterATryThatFailed() = runBlocking {
        sync.enable()
        sync.disable()
        hidden = setOf(app("a").app)
        server.itemError = 503 to "unavailable"
        sync.enable()
        sync.disable()
        server.itemError = null
        sync.enable()
        assertNull(view.question)
        assertFalse("com.a" in server.saved!!)
    }

    /** The server said no, so a copy with the same text is another phone's, and its change is taken over. */
    @Test fun aRefusedSaveIsNotMistakenForThisPhonesCopy() = runBlocking {
        sync.enable()
        val first = phone
        edit(first.layout.columns + 1)
        val tried = syncDoc(phone.layout, phone.appearance)
        server.refusePut = 413 to "payload_too_large"
        sync.onLocalChange()
        server.refusePut = null
        phone = first
        server.save(tried.encode())
        sync.syncNow()
        assertNull(view.question)
        assertEquals(tried.layout.columns, phone.layout.columns)
        assertEquals(tried.encode(), server.saved)
    }

    @Test fun aLayoutThatCannotBeSyncedWaitsBeforeLookingAgain() = runBlocking {
        sync.enable()
        val page = phone.layout.pages.first()
        phone = phone.copy(layout = phone.layout.copy(pages = listOf(page.copy(items = page.items + Placed(app("q"), page.items.first().x, page.items.first().y)))))
        assertFalse(phone.isSane())
        sync.onLocalChange()
        val before = server.log.size
        sync.onForeground()
        assertEquals(before, server.log.size)
        rig.time += 15 * 60_000
        sync.onForeground()
        assertTrue(server.log.size > before)
    }

    @Test fun withoutAChecksumAnAppAddedElsewhereButHiddenHereIsNotLostToAnEdit() = runBlocking {
        hidden = setOf(app("a").app)
        val shown = phone
        sync.enable()
        forgetSha()
        server.save(shown.encode())
        edit()
        sync.syncNow()
        assertNotNull(view.question)
        assertEquals(shown.encode(), server.saved)
    }

    private val savedColumns get() = (fromPayload(server.saved!!) as Parsed.Ok).doc.layout.columns

    @Test fun anEditAfterALostAnswerIsSentWithoutAsking() = runBlocking {
        // The very first save, and a later one.
        for (columns in listOf(6, 7)) {
            server.loseAnswer = true
            if (columns == 6) sync.enable() else { edit(5); sync.onLocalChange() }
            assertFalse(server.loseAnswer)
            edit(columns)
            sync.onLocalChange()
            assertNull(view.question)
            assertEquals(columns, savedColumns)
            assertEquals(server.revision, state.revision)
        }
    }

    @Test fun anEditTakenBackAfterALostAnswerStaysTakenBack() = runBlocking {
        sync.enable()
        val first = phone.layout.columns
        server.loseAnswer = true
        edit(first + 1)
        sync.onLocalChange()
        edit(first)
        sync.syncNow()
        assertNull(view.question)
        assertEquals(first, phone.layout.columns)
        assertEquals(first, savedColumns)
    }

    @Test fun aCopyChangedElsewhereAfterALostAnswerIsAskedAbout() = runBlocking {
        sync.enable()
        server.loseAnswer = true
        edit(6)
        sync.onLocalChange()
        server.save(other.encode())
        edit(7)
        sync.onLocalChange()
        assertNotNull(view.question)
        assertEquals(other.encode(), server.saved)
    }

    @Test fun anEditThatCannotBeSentYetWaitsBeforeLookingAgain() = runBlocking {
        for (copy in listOf("""{"format":${PAYLOAD_FORMAT + 1}}""", "[]")) {
            server.saved = null
            sync.enable()
            server.save(copy)
            edit(if (phone.layout.columns == 5) 6 else 5)
            sync.onLocalChange()
            val before = server.log.size
            sync.onForeground()
            assertEquals(before, server.log.size)
            rig.time += 15 * 60_000
            sync.onForeground()
            assertTrue(server.log.size > before)
            sync.disable()
            rig.time += 15 * 60_000
        }
    }

    @Test fun aLayoutTooLargeToSendWaitsBeforeLookingAgain() = runBlocking {
        sync.enable()
        val long = "x".repeat(MAX_PAYLOAD_BYTES)
        phone = phone.copy(layout = phone.layout.copy(pages = phone.layout.pages.map { it.copy(id = long) }))
        sync.onLocalChange()
        assertEquals("This layout is too large to sync.", view.message)
        val before = server.log.size
        sync.onForeground()
        assertEquals(before, server.log.size)
    }

    @Test fun aSaveThatWorksEndsTheWaitAfterARefusal() = runBlocking {
        sync.enable()
        server.itemError = 409 to "sync_quota_exceeded"
        edit(6)
        sync.onLocalChange()
        server.itemError = null
        edit(5)
        sync.onLocalChange()
        assertEquals(5, savedColumns)
        server.itemError = 503 to "unavailable"
        edit(6)
        sync.onLocalChange()
        server.itemError = null
        sync.onForeground()
        assertEquals(6, savedColumns)
    }

    @Test fun anEditDuringAPullKeepsTheEarlierUndo() = runBlocking {
        val first = phone.layout.rows
        sync.enable()
        server.save(phone.copy(layout = phone.layout.copy(rows = 7)).encode())
        sync.syncNow()
        assertEquals(first, rig.file.read().previous!!.layout.rows)
        server.save(phone.copy(layout = phone.layout.copy(rows = 8)).encode())
        beforeSwap = { edit() }
        sync.syncNow()
        assertNotNull(view.question)
        assertEquals(first, rig.file.read().previous!!.layout.rows)
    }

    @Test fun usingASavedLayoutThatIsAlreadyHereKeepsTheEarlierUndo() = runBlocking {
        val first = phone.layout.rows
        sync.enable()
        server.save(phone.copy(layout = phone.layout.copy(rows = 7)).encode())
        sync.syncNow()
        server.save(phone.copy(layout = phone.layout.copy(rows = 8)).encode())
        edit()
        sync.syncNow()
        phone = view.question!!.doc
        sync.useSaved()
        assertEquals(first, rig.file.read().previous!!.layout.rows)
    }

    /** The widget is set up for this phone's work profile, and something else is moved before the first look. */
    @Test fun withoutAChecksumAWidgetSetUpHereAsksNothing() = runBlocking {
        val theirs = phone.layout.mapItems { if (it is WidgetItem) it.copy(user = 10, widgetId = null) else it }
        phone = syncDoc(theirs, phone.appearance)
        sync.enable()
        forgetSha()
        phone = phone.copy(layout = phone.layout.mapItems { if (it is WidgetItem) it.copy(user = 11, widgetId = 5) else it })
        edit()
        sync.onLocalChange()
        assertNull(view.question)
        assertEquals(5, (fromPayload(server.saved!!) as Parsed.Ok).doc.layout.columns)
    }

    @Test fun aTooLargeAnswerWithoutItsCodeSaysSo() = runBlocking {
        server.itemError = 413 to "proxy"
        sync.enable()
        assertEquals("This layout is too large to sync.", view.message)
    }

    @Test fun aRefusedSaveWaitsBeforeAskingAgain() = runBlocking {
        sync.enable()
        server.apiError = 429 to "rate_limited"
        edit()
        sync.onLocalChange()
        val before = server.log.size
        sync.onForeground()
        assertEquals(before, server.log.size)
        rig.time += 15 * 60_000
        sync.onForeground()
        assertTrue(server.log.size > before)
    }

    @Test fun aRefusedLayoutIsAnOrdinaryError() = runBlocking {
        server.apiError = 400 to "invalid_item"
        sync.enable()
        assertFalse(state.unsupported)
        assertEquals("Enzonic couldn't accept this layout. Update Home and try again.", view.message)

        server.apiError = 400 to "validation_failed"
        sync.syncNow()
        assertFalse(state.unsupported)
    }

    @Test fun pullsAtMostEveryFifteenMinutes() = runBlocking {
        sync.enable()
        val before = server.log.size
        rig.time += 14 * 60_000
        sync.onForeground()
        assertEquals(before, server.log.size)
        rig.time += 60_000
        sync.onForeground()
        assertEquals(before + 1, server.log.size)
    }

    @Test fun offlineKeepsTheEditForLater() = runBlocking {
        sync.enable()
        server.apiError = 503 to "auth_unavailable"
        edit()
        sync.onLocalChange()
        assertEquals(1L, state.revision)
        server.apiError = null
        sync.onForeground()
        assertEquals(2L, state.revision)
    }

    @Test fun deletingTurnsSyncOff() = runBlocking {
        sync.enable()
        sync.deleteSaved()
        assertEquals("\"1\"", server.writes().last().headers["If-Match"])
        assertNull(server.saved)
        assertFalse(state.enabled)
    }

    @Test fun aCopyDeletedElsewhereIsNotRecreated() = runBlocking {
        sync.enable()
        server.saved = null
        sync.syncNow()
        assertFalse(state.enabled)
        assertNull(server.saved)
        assertNotNull(view.message)
    }

    @Test fun switchedOffNothingIsSent() = runBlocking {
        sync.enable()
        sync.disable()
        val before = server.log.size
        edit()
        sync.onLocalChange()
        rig.time += 60 * 60_000
        sync.onForeground()
        assertEquals(before, server.log.size)
    }

    @Test fun aPullKeepsWhatWasNeverSentAndSendsNothingBack() = runBlocking {
        val secret = AppKey("com.secret", "com.secret.Main")
        val widget = WidgetItem("h", "com.secret/.Widget", "Secret", widgetId = 9)
        val up = Action(GestureAction.APP, secret)
        hidden = setOf(secret)
        phone = SyncDoc(
            layout = Layout(pages = listOf(Page("p1", listOf(Placed(app("a"), 0, 0), Placed(widget, 0, 1, 2, 2))))),
            appearance = Appearance(gestures = Gestures(up = up)),
        )
        sync.enable()
        val theirs = syncDoc(phone.layout.copy(rows = 7), phone.appearance, hidden)
        server.save(theirs.encode())
        sync.syncNow()
        assertEquals(7, phone.layout.rows)
        assertEquals(widget, phone.layout.find("h"))
        assertEquals(up, phone.appearance.gestures.up)

        sync.onLocalChange()
        rig.time += 16 * 60_000
        sync.onForeground()
        assertEquals(1, server.writes().size)
    }
}
