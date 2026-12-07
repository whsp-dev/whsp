package dev.whsp.ui.components.code

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.theme.WhspTheme

// Two characters of JetBrains Mono (each 0.6em wide): the `$ ` prompt that wrapped lines hang under.
private const val PROMPT_EM = 1.2f

/**
 * Commands to copy (`site/CodeBlock.svelte`), in a [KeyField]'s well, each after a phosphor `$` prompt. Lines starting with `#`
 * are comments, shown muted. Copy leaves out the prompts and the comments. Long lines wrap under their own text, never scroll.
 * With [share], the button hands them to the system's share sheet instead, which has Copy too: for commands meant to leave the
 * app. [label] names the button.
 */
@Composable
fun CodeBlock(code: String, label: String, modifier: Modifier = Modifier, share: Boolean = false) {
    val colors = WhspTheme.colors
    val lines = code.split('\n')
    val commands = lines.filterNot { it.trim().startsWith("#") }.joinToString("\n").trim()
    val text =
        buildAnnotatedString {
            lines.forEach { line ->
                val comment = line.trim().startsWith("#")
                val blank = line.isBlank()
                val indent = if (comment || blank) TextIndent.None else TextIndent(firstLine = 0.em, restLine = PROMPT_EM.em)
                withStyle(ParagraphStyle(textIndent = indent)) {
                    when {
                        comment -> withStyle(SpanStyle(color = colors.fgMuted)) { append(line) }
                        blank -> append(" ")
                        else -> {
                            withStyle(SpanStyle(color = colors.accent)) { append("$ ") }
                            append(line)
                        }
                    }
                }
            }
        }
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .frame(colors.border)
            .background(colors.bgSubtle),
    ) {
        BasicText(
            text = text,
            style = WhspTheme.type.code.copy(color = colors.fgPrimary),
            modifier =
            Modifier
                .weight(1f)
                .padding(horizontal = WhspTheme.spacing.three, vertical = WhspTheme.spacing.two)
                .clearAndSetSemantics { this.text = AnnotatedString(commands) },
        )
        if (share) ShareButton(commands, label) else CopyButton(commands, label, attached = true)
    }
}
