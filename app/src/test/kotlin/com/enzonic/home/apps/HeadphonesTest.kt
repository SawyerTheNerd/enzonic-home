package com.enzonic.home.apps

import com.enzonic.home.notifications.ChosenApp
import org.junit.Assert.assertEquals
import org.junit.Test

class HeadphonesTest {
    private val audio = 1
    private val apps = listOf("music" to audio, "music" to audio, "mail" to -1, "podcasts" to audio)

    private fun offers(prefs: HeadphonePrefs, excluded: Set<String> = emptySet()) =
        headphoneOffers(apps, { PackageKey(it.first, 0) }, { it.second }, prefs, excluded.map { PackageKey(it, 0) }.toSet())
            .map { it.first }

    private val on = HeadphonePrefs(enabled = true)

    @Test
    fun offersNothingUntilTurnedOn() = assertEquals(emptyList<String>(), offers(HeadphonePrefs()))

    @Test
    fun guessesAudioAppsOnce() = assertEquals(listOf("music", "podcasts"), offers(on))

    @Test
    fun chosenAppsReplaceTheGuess() = assertEquals(listOf("mail"), offers(on.copy(apps = setOf(ChosenApp("mail")))))

    @Test
    fun hiddenAppsAreNeverOffered() {
        assertEquals(listOf("podcasts"), offers(on, excluded = setOf("music")))
        assertEquals(emptyList<String>(), offers(on.copy(apps = setOf(ChosenApp("mail"))), excluded = setOf("mail")))
    }
}
