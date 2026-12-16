package dev.whsp.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class StatusBarScrimTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `scrim is solid over the top inset and fades to transparent below it`() {
        compose.setContent {
            Box(
                Modifier
                    .testTag(BOX_TAG)
                    .size(100.dp)
                    .background(Color.Red)
                    .statusBarScrim(insets = WindowInsets(top = 40.dp), color = Color.Black, fade = 16.dp),
            )
        }
        val pixels = compose.onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
        val x = pixels.width / 2
        val insetY = with(compose.density) { 20.dp.roundToPx() }
        val fadeY = with(compose.density) { 48.dp.roundToPx() }
        val belowY = with(compose.density) { 70.dp.roundToPx() }

        assertEquals(Color.Black, pixels[x, insetY])
        val midFade = pixels[x, fadeY]
        assertTrue(midFade.red > 0.1f && midFade.red < 0.9f, "Expected blended pixel in fade band, got $midFade")
        assertEquals(Color.Red, pixels[x, belowY])
    }

    @Test
    fun `scrim draws nothing when the top inset is zero`() {
        compose.setContent {
            Box(
                Modifier
                    .testTag(BOX_TAG)
                    .size(100.dp)
                    .background(Color.Red)
                    .statusBarScrim(insets = WindowInsets(top = 0.dp), color = Color.Black, fade = 16.dp),
            )
        }
        val pixels = compose.onNodeWithTag(BOX_TAG).captureToImage().toPixelMap()
        val x = pixels.width / 2
        val topY = with(compose.density) { 1.dp.roundToPx() }

        assertEquals(Color.Red, pixels[x, topY])
    }

    private companion object {
        const val BOX_TAG = "scrim-box"
    }
}
