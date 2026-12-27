package pl.mati.carosconnect

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/** Wersja z Google Play nie ma sklepu z aplikacjami do radia (zasady Play). */
@Composable
fun RadioStoreCard(@Suppress("UNUSED_PARAMETER") onOpen: () -> Unit) {}

@Composable
fun RadioStoreSheet(onDismiss: () -> Unit) { LaunchedEffect(Unit) { onDismiss() } }
