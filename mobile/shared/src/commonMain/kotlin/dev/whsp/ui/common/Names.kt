package dev.whsp.ui.common

import androidx.compose.runtime.Composable
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.list_end
import dev.whsp.ui.resources.list_middle
import org.jetbrains.compose.resources.stringResource

/** [names] as one phrase in the reader's language ("a, b and c"), the way the web's `Intl.ListFormat` joins them. */
@Composable
fun nameList(names: List<String>): String {
    if (names.size <= 1) return names.firstOrNull().orEmpty()
    var joined = names.first()
    for (name in names.subList(1, names.size - 1)) joined = stringResource(Res.string.list_middle, joined, name)
    return stringResource(Res.string.list_end, joined, names.last())
}
