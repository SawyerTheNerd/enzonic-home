package com.enzonic.home.model

import kotlinx.serialization.Serializable

/** A look the owner saved under a name. Only the parts of [look] that make up a theme are used. */
@Serializable
data class SavedTheme(val id: String, val name: String, val look: Appearance)

/** Every saved look, in the order they were made. */
@Serializable
data class MyThemes(val themes: List<SavedTheme> = emptyList())
