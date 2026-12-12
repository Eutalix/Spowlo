package com.bobbyesp.desktop

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

/** Resolves a shared string outside composition, for notifications, logs and callbacks. */
fun desktopString(resource: StringResource, vararg args: Any): String = runBlocking {
    if (args.isEmpty()) getString(resource)
    else getString(resource, *args.map { it.toString() }.toTypedArray())
}

/** Resolves a shared plural outside composition. */
fun desktopPlural(resource: PluralStringResource, quantity: Int, vararg args: Any): String = runBlocking {
    if (args.isEmpty()) getPluralString(resource, quantity)
    else getPluralString(resource, quantity, *args.map { it.toString() }.toTypedArray())
}
