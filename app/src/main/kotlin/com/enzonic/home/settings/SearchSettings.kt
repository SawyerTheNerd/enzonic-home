package com.enzonic.home.settings

import android.Manifest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.graph
import com.enzonic.home.search.Engine
import com.enzonic.home.search.SearchLook
import com.enzonic.home.search.SearchSettingsData
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SwitchRow
import com.enzonic.home.ui.rememberPermission

@Composable
fun SearchSettings(host: SettingsActivity) {
    val search = host.graph.search
    val config by search.settings.state.collectAsStateWithLifecycle()
    val history by search.history.state.collectAsStateWithLifecycle()
    val contacts = rememberPermission(Manifest.permission.READ_CONTACTS)
    val calendar = rememberPermission(Manifest.permission.READ_CALENDAR)
    fun edit(change: (SearchSettingsData) -> SearchSettingsData) = search.settings.update(change)

    SectionTitle("Results")
    ChoiceRow("Apps in results", SearchLook.entries, config.look, { it.title }, "The text-only style always lists them") { look ->
        edit { it.copy(look = look) }
    }

    SectionTitle("What search looks through")
    SwitchRow("Apps", checked = true, detail = "Always searched", enabled = false) {}
    SwitchRow("App shortcuts", config.shortcuts, "Actions inside apps, such as a new message") { on -> edit { it.copy(shortcuts = on) } }
    SwitchRow("Contacts", config.contacts, "Names stay on this phone") { on ->
        edit { it.copy(contacts = on) }
        if (on && !contacts.granted) contacts.ask()
    }
    if (config.contacts && !contacts.granted) {
        ActionRow("Allow access to contacts", icon = Glyphs.Person, detail = "Search can't see them yet", onClick = contacts.ask)
    }
    SwitchRow("Calendar events", config.events, "The next 60 days, from the calendars shown in your feed. Left out while your calendar app is hidden or locked.") { on ->
        edit { it.copy(events = on) }
        if (on && !calendar.granted) calendar.ask()
    }
    if (config.events && !calendar.granted) {
        ActionRow("Allow access to your calendar", icon = Glyphs.Calendar, detail = "Search can't see events yet", onClick = calendar.ask)
    }
    SwitchRow("Notes and tasks", config.lists, "The ones you keep in Home") { on -> edit { it.copy(lists = on) } }
    SwitchRow("Settings pages", config.settings, "Android settings and Home settings") { on -> edit { it.copy(settings = on) } }
    SwitchRow("Calculator", config.calculator, "Type a sum such as 12*7, or 5 km in miles") { on -> edit { it.copy(calculator = on) } }
    SwitchRow("Weather", config.weather, "Type weather to see the forecast for your place") { on -> edit { it.copy(weather = on) } }

    SectionTitle("Web")
    SwitchRow(
        "Web search", config.web,
        if (config.web && config.suggestions) {
            "Web results below what was found on this phone"
        } else {
            "Nothing you type is sent anywhere until you open a web result, or press Go when nothing else matches"
        },
    ) { on -> edit { it.copy(web = on) } }
    if (config.web) {
        ChoiceRow("Search engine", Engine.entries, config.engine, { it.title }) { engine -> edit { it.copy(engine = engine) } }
        SwitchRow(
            "Suggestions while you type", config.suggestions,
            "Sends what you type in search to ${config.engine.title} as you type. " +
                "Text that looks like a sum, unit conversion, phone number or web address is not sent.",
        ) { on -> edit { it.copy(suggestions = on) } }
        if (config.suggestions) {
            SwitchRow(
                "Only on unmetered networks", config.unmeteredOnly,
                "No suggestions on mobile data or a network marked as metered",
            ) { on -> edit { it.copy(unmeteredOnly = on) } }
        }
    }

    SectionTitle("History")
    ActionRow(
        "Clear search history",
        icon = Glyphs.Trash,
        detail = if (history.isEmpty()) "There is nothing to clear" else "Forgets which apps you opened from Home",
        enabled = history.isNotEmpty(),
    ) { search.clearHistory() }
}
