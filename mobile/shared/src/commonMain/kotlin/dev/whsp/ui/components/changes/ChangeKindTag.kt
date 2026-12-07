package dev.whsp.ui.components.changes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.ui.changes.ChangeKind
import dev.whsp.ui.components.text.Tag
import dev.whsp.ui.components.text.TagTone
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.changes_kind_better
import dev.whsp.ui.resources.changes_kind_fixed
import dev.whsp.ui.resources.changes_kind_new
import org.jetbrains.compose.resources.stringResource

/** A change's kind in the change log, as the web's ChangeKindTag: new in phosphor, better and fixed plain. */
@Composable
fun ChangeKindTag(kind: ChangeKind, modifier: Modifier = Modifier) {
    val text =
        when (kind) {
            ChangeKind.New -> stringResource(Res.string.changes_kind_new)
            ChangeKind.Better -> stringResource(Res.string.changes_kind_better)
            ChangeKind.Fixed -> stringResource(Res.string.changes_kind_fixed)
        }
    Tag(text, modifier, tone = if (kind == ChangeKind.New) TagTone.Now else TagTone.Plain)
}
