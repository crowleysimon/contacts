package com.crowleysimon.contacts.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets as OverriddenWindowInsets
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.screens.edit.EditScreen
import com.crowleysimon.contacts.ui.screens.search.SearchCallbacks
import com.crowleysimon.contacts.ui.screens.search.SearchScreen
import com.crowleysimon.contacts.ui.theme.ContactsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The hint bar owns the bottom inset, including the IME. A screen that also
 * applies `imePadding()` to its root lifts the whole screen (and the bar node)
 * above the app root, so the emulator contract sees a floating bar at
 * `[0,748][640,818]` instead of a bottom-pinned `[0,748][640,960]`.
 *
 * These tests inject a navigation-bar and IME inset and fail if a screen adds
 * its own IME padding on top of the [com.crowleysimon.family.ui.components.HintBar]
 * inset handling.
 */
@RunWith(RobolectricTestRunner::class)
class HintBarEdgeToEdgeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val controller = AppController(Navigator())

    @Composable
    private fun withSystemInsets(content: @Composable () -> Unit) {
        DeviceConfigurationOverride(
            DeviceConfigurationOverride.OverriddenWindowInsets(
                WindowInsetsCompat.Builder()
                    .setInsets(
                        WindowInsetsCompat.Type.navigationBars(),
                        Insets.of(0, 0, 0, 96),
                    )
                    .setInsets(
                        WindowInsetsCompat.Type.ime(),
                        Insets.of(0, 0, 0, 240),
                    )
                    .build(),
            ),
        ) {
            ContactsTheme(content = content)
        }
    }

    private fun assertHintBarPinnedToRootBottom() {
        // DeviceConfigurationOverride exposes the host and content roots; either
        // carries the same full-window bounds.
        val root = composeRule.onAllNodes(isRoot())[0].getUnclippedBoundsInRoot()
        val bar = composeRule.onNodeWithTag("hint-bar").getUnclippedBoundsInRoot()

        assertEquals("hint bar must span the app width", root.left.value, bar.left.value, 0.5f)
        assertEquals("hint bar must span the app width", root.right.value, bar.right.value, 0.5f)
        assertEquals(
            "hint bar must stay pinned to the app root while the IME inset shows",
            root.bottom.value,
            bar.bottom.value,
            0.5f,
        )
    }

    @Test
    fun searchHintBarStaysPinnedToTheRootWithTheImeInsetShowing() {
        composeRule.setContent {
            withSystemInsets {
                SearchScreen(
                    query = "042",
                    results = emptyList(),
                    callbacks = SearchCallbacks(
                        onQueryChange = {},
                        onOpen = {},
                        onActions = {},
                        onClose = {},
                    ),
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()

        assertHintBarPinnedToRootBottom()
    }

    @Test
    fun editHintBarStaysPinnedToTheRootWithTheImeInsetShowing() {
        composeRule.setContent {
            withSystemInsets {
                EditScreen(
                    existing = null,
                    loading = false,
                    missing = false,
                    save = { Result.success(1L) },
                    onSaved = {},
                    onBack = {},
                    controller = controller,
                )
            }
        }
        composeRule.waitForIdle()

        assertHintBarPinnedToRootBottom()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h240dp-mdpi")
    fun editMissingStateKeepsNavigationBarInsetBackgroundColoured() {
        val navBarPx = 96
        var background = Color.Unspecified
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.OverriddenWindowInsets(
                    WindowInsetsCompat.Builder()
                        .setInsets(
                            WindowInsetsCompat.Type.navigationBars(),
                            Insets.of(0, 0, 0, navBarPx),
                        )
                        .build(),
                ),
            ) {
                ContactsTheme(darkTheme = false) {
                    background = MaterialTheme.colorScheme.background
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = background,
                    ) {
                        EditScreen(
                            existing = null,
                            loading = false,
                            missing = true,
                            save = { Result.success(1L) },
                            onSaved = {},
                            onBack = {},
                            controller = controller,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val expected = background
        for (y in (pixels.height - navBarPx) until pixels.height) {
            for (x in 0 until pixels.width) {
                val pixel = pixels[x, y]
                assertEquals("red at ($x, $y)", expected.red, pixel.red, 0.01f)
                assertEquals("green at ($x, $y)", expected.green, pixel.green, 0.01f)
                assertEquals("blue at ($x, $y)", expected.blue, pixel.blue, 0.01f)
            }
        }
    }
}
