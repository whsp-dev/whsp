package dev.whsp.ui.home

import androidx.compose.runtime.Immutable

/** The signed-in home until the inbox comes (A4): who is signed in. */
@Immutable
data class HomeUiState(val email: String = "")
