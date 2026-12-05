package dev.whsp.ui.signup

import androidx.compose.runtime.Composable
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.strength_another_word
import dev.whsp.ui.resources.strength_common
import dev.whsp.ui.resources.strength_fair
import dev.whsp.ui.resources.strength_good
import dev.whsp.ui.resources.strength_has_email
import dev.whsp.ui.resources.strength_longer
import dev.whsp.ui.resources.strength_nearly_strong
import dev.whsp.ui.resources.strength_strong
import dev.whsp.ui.resources.strength_too_short
import dev.whsp.ui.resources.strength_too_short_hint
import dev.whsp.ui.resources.strength_weak
import org.jetbrains.compose.resources.stringResource

/** The level's name, lower case as the web shows it ("too short", "fair"). */
@Composable
internal fun StrengthLevel.text(): String = stringResource(
    when (this) {
        StrengthLevel.TooShort -> Res.string.strength_too_short
        StrengthLevel.Weak -> Res.string.strength_weak
        StrengthLevel.Fair -> Res.string.strength_fair
        StrengthLevel.Good -> Res.string.strength_good
        StrengthLevel.Strong -> Res.string.strength_strong
    },
)

@Composable
internal fun StrengthHint.text(): String = when (this) {
    StrengthHint.TooShort -> stringResource(Res.string.strength_too_short_hint, PASSWORD_MIN.toString())
    StrengthHint.HasEmail -> stringResource(Res.string.strength_has_email)
    StrengthHint.Common -> stringResource(Res.string.strength_common)
    StrengthHint.Longer -> stringResource(Res.string.strength_longer)
    StrengthHint.AnotherWord -> stringResource(Res.string.strength_another_word)
    StrengthHint.NearlyStrong -> stringResource(Res.string.strength_nearly_strong)
}
