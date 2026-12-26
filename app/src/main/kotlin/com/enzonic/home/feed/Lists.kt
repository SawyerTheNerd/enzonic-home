package com.enzonic.home.feed

import kotlinx.serialization.Serializable

/** [due] is a day as counted from 1970-01-01, or null. */
@Serializable
data class Task(
    val id: String,
    val text: String,
    val done: Boolean = false,
    val due: Long? = null,
    val created: Long = 0,
)

@Serializable
data class Note(val id: String, val text: String, val edited: Long = 0)

@Serializable
data class FeedLists(val tasks: List<Task> = emptyList(), val notes: List<Note> = emptyList()) {
    /** Replaces the task with the same id, or adds it at the end. */
    fun save(task: Task) = copy(tasks = tasks.replaceOrAdd(task, tasks.indexOfFirst { it.id == task.id }, tasks.size))

    fun save(note: Note) = copy(notes = notes.replaceOrAdd(note, notes.indexOfFirst { it.id == note.id }, 0))

    fun without(task: Task) = copy(tasks = tasks.filterNot { it.id == task.id })
    fun without(note: Note) = copy(notes = notes.filterNot { it.id == note.id })

    /** Puts a deleted item back where it was, leaving later changes alone. */
    fun restore(task: Task, at: Int) =
        if (tasks.any { it.id == task.id }) this else copy(tasks = tasks.toMutableList().apply { add(at.coerceIn(0, size), task) })

    fun restore(note: Note, at: Int) =
        if (notes.any { it.id == note.id }) this else copy(notes = notes.toMutableList().apply { add(at.coerceIn(0, size), note) })

    fun clearDone() = copy(tasks = tasks.filterNot { it.done })
}

private fun <T> List<T>.replaceOrAdd(item: T, found: Int, addAt: Int): List<T> =
    toMutableList().apply { if (found >= 0) set(found, item) else add(addAt, item) }

/** Open tasks first: by due day, so overdue ones lead, then those without a day as added. Done ones last. */
fun orderTasks(tasks: List<Task>): List<Task> =
    tasks.sortedWith(compareBy<Task>({ it.done }, { if (it.done) Long.MAX_VALUE else it.due ?: Long.MAX_VALUE }, { it.created }))

fun Task.overdue(today: Long): Boolean = !done && due != null && due < today

fun noteTitle(text: String): String = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: "Empty note"

fun notePreview(text: String): String = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.drop(1).joinToString(" ")

/** Material's date picker speaks in UTC midnights. */
fun dayFromPicker(utcMillis: Long): Long = Math.floorDiv(utcMillis, 86_400_000L)

fun dayToPicker(day: Long): Long = day * 86_400_000L
