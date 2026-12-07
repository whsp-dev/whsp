package dev.whsp.ui.changes

import androidx.compose.runtime.Immutable

/** What's new: this platform's [releases], newest first, and the versions of those this phone hadn't shown ([unseen]). */
@Immutable
data class ChangesUiState(val releases: List<Release>, val unseen: Set<String>)
