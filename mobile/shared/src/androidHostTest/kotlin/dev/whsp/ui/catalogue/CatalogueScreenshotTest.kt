package dev.whsp.ui.catalogue

import android.provider.Settings
import com.github.takahirom.roborazzi.captureRoboImage
import dev.whsp.ui.catalogue.section.CatalogueSectionFrame
import dev.whsp.ui.catalogue.section.catalogueSections
import dev.whsp.ui.theme.ThemeChoice
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pins every catalogue section in both themes against the images in src/androidHostTest/screenshots, drawn on the JVM by
 * Robolectric's native graphics (no device): `verifyRoborazziAndroidHostTest` fails on a changed pixel, and
 * `recordRoborazziAndroidHostTest` writes new images after a change that's meant. A phone's width at twice the density, as the
 * web's full-resolution screenshots are taken.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class CatalogueScreenshotTest(private val section: String, private val theme: ThemeChoice) {
    // "Remove animations", as a reader can ask: the cursor holds still and the spinner stops. A blink or a spin never lets the
    // main looper go idle, so each capture would wait out a timeout, and the image would depend on where the animation was.
    @Before
    fun removeAnimations() {
        Settings.Global.putFloat(
            RuntimeEnvironment.getApplication().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
    }

    @Test
    fun `each catalogue section looks as pinned`() {
        val name = section.replace('_', '-')
        captureRoboImage("src/androidHostTest/screenshots/$name-${theme.name.lowercase()}.png") {
            CatalogueSectionFrame(catalogueSections.first { it.id == section }, theme)
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun parameters(): List<Array<Any>> =
            catalogueSections.flatMap { section -> listOf(ThemeChoice.Dark, ThemeChoice.Light).map { arrayOf(section.id, it) } }
    }
}
