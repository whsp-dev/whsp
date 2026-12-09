package dev.whsp.ui.update

import androidx.compose.runtime.Immutable
import dev.whsp.data.UpdateNeed
import dev.whsp.data.UpdateSource

/**
 * Update whsp (design/force-update.md): why this app must be updated ([need]: the server's minimum, or a newer vault), the
 * [server]'s host and this app's [version] for the sentence, and where it updates from ([source]), for the button.
 */
@Immutable
data class UpdateUiState(val need: UpdateNeed? = null, val server: String = "", val version: String = "", val source: UpdateSource = UpdateSource.GooglePlay)
