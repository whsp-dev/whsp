package dev.whsp.ui.catalogue.section

import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.catalogue_alerts_and_busy
import dev.whsp.ui.resources.catalogue_buttons
import dev.whsp.ui.resources.catalogue_card
import dev.whsp.ui.resources.catalogue_code_and_keys
import dev.whsp.ui.resources.catalogue_devices
import dev.whsp.ui.resources.catalogue_dialog_and_sheet
import dev.whsp.ui.resources.catalogue_empty_state
import dev.whsp.ui.resources.catalogue_field_with_button
import dev.whsp.ui.resources.catalogue_fields
import dev.whsp.ui.resources.catalogue_inbox
import dev.whsp.ui.resources.catalogue_logo_and_cursor
import dev.whsp.ui.resources.catalogue_message_detail
import dev.whsp.ui.resources.catalogue_page_heading
import dev.whsp.ui.resources.catalogue_settings
import dev.whsp.ui.resources.catalogue_tabs
import dev.whsp.ui.resources.catalogue_tags
import dev.whsp.ui.resources.catalogue_text_area
import dev.whsp.ui.resources.catalogue_toggles
import dev.whsp.ui.resources.catalogue_topic_row
import dev.whsp.ui.resources.sample_heading_description
import dev.whsp.ui.resources.sample_heading_step
import dev.whsp.ui.resources.sample_heading_title
import org.jetbrains.compose.resources.stringResource

/** Every component, in the order design/LANGUAGE.md lists them. */
val catalogueSections: List<CatalogueSection> =
    listOf(
        CatalogueSection(Res.string.catalogue_logo_and_cursor) { LogoAndCursor() },
        CatalogueSection(Res.string.catalogue_page_heading) {
            PageHeading(
                title = stringResource(Res.string.sample_heading_title),
                step = stringResource(Res.string.sample_heading_step),
                description = stringResource(Res.string.sample_heading_description),
            )
        },
        CatalogueSection(Res.string.catalogue_buttons) { Buttons() },
        CatalogueSection(Res.string.catalogue_fields) { Fields() },
        CatalogueSection(Res.string.catalogue_text_area) { TextAreas() },
        CatalogueSection(Res.string.catalogue_field_with_button) { FieldsWithButton() },
        CatalogueSection(Res.string.catalogue_tags) { Tags() },
        CatalogueSection(Res.string.catalogue_card) { Cards() },
        CatalogueSection(Res.string.catalogue_message_detail) { Messages() },
        CatalogueSection(Res.string.catalogue_inbox) { InboxParts() },
        CatalogueSection(Res.string.catalogue_topic_row) { Topics() },
        CatalogueSection(Res.string.catalogue_settings) { Settings() },
        CatalogueSection(Res.string.catalogue_devices) { DevicesParts() },
        CatalogueSection(Res.string.catalogue_alerts_and_busy) { Alerts() },
        CatalogueSection(Res.string.catalogue_empty_state) { Empty() },
        CatalogueSection(Res.string.catalogue_tabs) { TabsDemo() },
        CatalogueSection(Res.string.catalogue_toggles) { Toggles() },
        CatalogueSection(Res.string.catalogue_dialog_and_sheet) { Overlays() },
        CatalogueSection(Res.string.catalogue_code_and_keys) { Code() },
    )
