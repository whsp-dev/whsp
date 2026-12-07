package dev.whsp.ui.changes

import androidx.lifecycle.ViewModel

/** What's new (design/changelog.md): the releases, those not shown before marked, and, once open, everything seen. */
class ChangesViewModel(whatsNew: WhatsNew) : ViewModel() {
    val uiState = ChangesUiState(whatsNew.releases, whatsNew.unseen().map { it.version }.toSet())

    init {
        whatsNew.markSeen()
    }
}
