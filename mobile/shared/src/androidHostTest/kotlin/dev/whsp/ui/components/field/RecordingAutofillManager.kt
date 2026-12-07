package dev.whsp.ui.components.field

import android.view.autofill.AutofillManager
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAutofillManager

/** Android's [AutofillManager] under Robolectric, recording the `commit` and `cancel` calls Compose makes to it, in order. */
@Implements(AutofillManager::class)
class RecordingAutofillManager : ShadowAutofillManager() {
    @Implementation
    fun commit() {
        calls += COMMIT
    }

    @Implementation
    fun cancel() {
        calls += CANCEL
    }

    companion object {
        const val COMMIT = "commit"
        const val CANCEL = "cancel"

        /** Every call since the last [reset], across instances: Robolectric makes the shadow, so a test can't hold it. */
        val calls = mutableListOf<String>()
    }
}
