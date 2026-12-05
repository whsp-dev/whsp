package dev.whsp.ui.home

import androidx.compose.runtime.Immutable

/** The signed-in home until the inbox comes (A4): who is signed in, and whether Lock or Sign out is under way. */
@Immutable
data class HomeUiState(val email: String = "", val busy: Boolean = false)
