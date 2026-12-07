package dev.whsp.ui.components.code

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.button.IconButtonFrame
import dev.whsp.ui.components.modifier.startHairline
import dev.whsp.ui.components.platform.plainTextClip
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.app_name
import dev.whsp.ui.resources.copied
import dev.whsp.ui.theme.WhspTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

// CopyButton.svelte: the check stays for two seconds.
private const val COPIED_MS = 2000L

// A copy button flush at the end of a well is at least as tall as a small button (`min-h-8`).
private val AttachedMinHeight = 32.dp

internal val CopyIcon = 16.dp

/**
 * Copies [value]; [label] names what for screen readers ("Copy publish key of alerts"). It shows a check in phosphor for two
 * seconds after, and says "Copied" (`CopyButton.svelte`). [attached] sits flush at the end of a well, behind a hairline.
 */
@Composable
fun CopyButton(value: String, label: String, modifier: Modifier = Modifier, attached: Boolean = false) {
    val clipboard = LocalClipboard.current
    val copiedText = stringResource(Res.string.copied)
    val clipLabel = stringResource(Res.string.app_name)
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(COPIED_MS)
            copied = false
        }
    }
    val colors = WhspTheme.colors
    IconButtonFrame(
        icon = if (copied) Lucide.Check else Lucide.Copy,
        label = label,
        onClick = {
            scope.launch {
                clipboard.setClipEntry(plainTextClip(clipLabel, value))
                copied = true
            }
        },
        modifier =
        modifier.semantics {
            stateDescription = if (copied) copiedText else ""
            liveRegion = LiveRegionMode.Polite
        },
        variant = if (attached) ButtonVariant.Ghost else ButtonVariant.Secondary,
        iconSize = CopyIcon,
        enabled = true,
        tint = if (copied) colors.accent else colors.fgPrimary,
        boxModifier = if (attached) Modifier.attachedButton(colors.border) else Modifier.size(AttachedMinHeight),
    )
}

/** A button flush at the end of a well: square at a small button's height or taller, behind a [hairline]. */
internal fun Modifier.attachedButton(hairline: Color): Modifier =
    width(AttachedMinHeight).fillMaxHeight().heightIn(min = AttachedMinHeight).startHairline(hairline)
