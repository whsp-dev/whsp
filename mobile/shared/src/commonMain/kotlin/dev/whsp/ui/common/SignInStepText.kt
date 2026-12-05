package dev.whsp.ui.common

import androidx.compose.runtime.Composable
import dev.whsp.data.SignInStep
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.step_checking
import dev.whsp.ui.resources.step_deriving
import dev.whsp.ui.resources.step_making_keys
import dev.whsp.ui.resources.step_opening
import org.jetbrains.compose.resources.stringResource

/** The busy line for a sign-in's (or a sign-up's, [makingAccount]) step, in the present continuous with an ellipsis. */
@Composable
fun SignInStep.text(makingAccount: Boolean = false): String = stringResource(
    when (this) {
        SignInStep.DerivingKeys -> if (makingAccount) Res.string.step_making_keys else Res.string.step_deriving
        SignInStep.Checking -> Res.string.step_checking
        SignInStep.Opening -> Res.string.step_opening
    },
)
