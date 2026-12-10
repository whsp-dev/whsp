package dev.whsp.ui.topic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.code.KeyField
import dev.whsp.ui.components.field.FieldHint
import dev.whsp.ui.components.navigation.SettingRow
import dev.whsp.ui.components.overlay.BottomSheet
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.topic_service_connect
import dev.whsp.ui.resources.topic_service_intro
import dev.whsp.ui.resources.topic_service_sheet_title
import dev.whsp.ui.resources.topic_service_url_copy
import dev.whsp.ui.resources.topic_webhook_url_hidden
import dev.whsp.ui.resources.topic_webhook_url_hide
import dev.whsp.ui.resources.topic_webhook_url_reveal
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * The services a webhook topic can take as they send (design/webhook-templates.html, the web's Service tab): one row each, its
 * name and what of it sends; a row opens its sheet, with the URL that names it and where to paste it. Only with a [url] to give.
 */
@Composable
internal fun ServicesCard(topicName: String, url: String, urlShown: Int) {
    var open by rememberSaveable(url) { mutableStateOf<String?>(null) }
    Card(stringResource(Res.string.topic_service_connect), padded = false, active = false) {
        SERVICES.forEachIndexed { index, service ->
            SettingRow(service.name, detail = stringResource(service.about), divider = index > 0, onClick = { open = service.template })
        }
    }
    val service = SERVICES.firstOrNull { it.template == open }
    BottomSheet(
        visible = service != null,
        onDismiss = { open = null },
        label = stringResource(Res.string.topic_service_sheet_title, service?.name.orEmpty(), topicName),
    ) {
        if (service != null) ServiceSetup(service, topicName, url, urlShown)
    }
}

/** A service's sheet: what it's for, the URL that names it, concealed as the topic's is, then its steps. */
@Composable
internal fun ServiceSetup(service: Service, topicName: String, url: String, urlShown: Int) {
    var revealed by rememberSaveable(url) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
        FieldHint(stringResource(Res.string.topic_service_intro))
        KeyField(
            service.url(url),
            label = stringResource(Res.string.topic_service_url_copy, service.name, topicName),
            concealFrom = urlShown,
            concealTail = service.suffix.length,
            revealed = revealed,
            revealLabel = stringResource(if (revealed) Res.string.topic_webhook_url_hide else Res.string.topic_webhook_url_reveal, topicName),
            onReveal = { revealed = !revealed },
            concealedLabel = stringResource(Res.string.topic_webhook_url_hidden),
        )
        Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
            service.steps.forEachIndexed { index, step -> StepLine(index + 1, step) }
        }
    }
}

/** One step, numbered as the web's list is, what it names of the service in the primary colour. */
@Composable
private fun StepLine(number: Int, step: ServiceStep) {
    val colors = WhspTheme.colors
    val text = if (step.ui == null) stringResource(step.text) else stringResource(step.text, step.ui)
    Row {
        Text("$number.", style = WhspTheme.type.prose, color = colors.fgMuted, modifier = Modifier.width(StepNumber))
        Text(emphasised(text, step.ui, colors.fgPrimary), style = WhspTheme.type.prose, color = colors.fgMuted)
    }
}

/** [text] with [ui], where it holds it, in [color] and medium weight. */
private fun emphasised(text: String, ui: String?, color: androidx.compose.ui.graphics.Color): AnnotatedString {
    val at = ui?.let { text.indexOf(it) } ?: -1
    if (ui == null || at < 0) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text.take(at))
        withStyle(SpanStyle(color = color, fontWeight = FontWeight.Medium)) { append(ui) }
        append(text.drop(at + ui.length))
    }
}

private val StepNumber = 20.dp
