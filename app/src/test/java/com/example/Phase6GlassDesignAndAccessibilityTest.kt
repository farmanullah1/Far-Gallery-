package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.ui.glass.GlassKind
import com.example.ui.glass.GlassSurface
import com.example.ui.glass.rememberGlass
import com.example.ui.nav.FarTab
import com.example.ui.nav.GlassBottomBar
import com.example.ui.nav.GlassNavRail
import com.example.ui.nav.PhotosSubNavBar
import com.example.ui.nav.PhotosSubTab
import com.example.ui.theme.FarTheme
import com.example.ui.theme.LocalGlass
import com.example.ui.theme.LocalReduceTransparency
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase6GlassDesignAndAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun farTheme_highContrastAndReduceTransparencyTokens() {
        var borderWidth = 0.dp
        var blur = (-1).dp
        var reduceTransparency = false
        var reducedMotion = false
        var highContrastToken = false

        composeRule.setContent {
            FarTheme(
                mode = ThemeMode.HighContrast,
                reduceMotion = true,
                reduceTransparency = false,
            ) {
                val g = LocalGlass.current
                borderWidth = g.borderWidth
                blur = g.blur
                highContrastToken = g.highContrast
                reduceTransparency = LocalReduceTransparency.current
                reducedMotion = LocalReducedMotion.current
                val glass = rememberGlass()
                GlassSurface(glass, RoundedCornerShape(20.dp), Modifier.size(120.dp), GlassKind.Bar) {
                    Text("High contrast surface")
                }
            }
        }

        assertTrue(highContrastToken)
        assertTrue(reduceTransparency)
        assertTrue(reducedMotion)
        assertEquals(1.5.dp, borderWidth)
        assertEquals(0.dp, blur)
    }

    @Test
    fun farTheme_standardGlassTokensRespectOpaqueFallback() {
        var borderWidth = 0.dp
        var blur = 0.dp
        var reduceTransparency = true

        composeRule.setContent {
            FarTheme(
                mode = ThemeMode.Light,
                reduceMotion = false,
                reduceTransparency = false,
            ) {
                val g = LocalGlass.current
                borderWidth = g.borderWidth
                blur = g.blur
                reduceTransparency = LocalReduceTransparency.current
                Box(Modifier.size(48.dp))
            }
        }

        assertEquals(0.75.dp, borderWidth)
        assertEquals(24.dp, blur)
        assertFalse(reduceTransparency)
    }

    @Test
    fun bottomBarAndSubNavBar_enforce48dpTargetsAndRtl() {
        var selectedTab = FarTab.Photos
        var selectedSub = PhotosSubTab.Library

        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                FarTheme(mode = ThemeMode.Amoled) {
                    val glass = rememberGlass()
                    PhotosSubNavBar(
                        glass = glass,
                        selected = selectedSub,
                        onSelect = { selectedSub = it },
                    )
                    GlassBottomBar(
                        glass = glass,
                        selected = selectedTab,
                        onSelect = { selectedTab = it },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("bottom_dock").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_photos").assertHeightIsAtLeast(48.dp).assertIsSelected()
        composeRule.onNodeWithTag("tab_camera").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(FarTab.Camera, selectedTab)
        composeRule.onNodeWithTag("tab_files").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(FarTab.Files, selectedTab)

        composeRule.onNodeWithTag("photos_sub_library").assertHeightIsAtLeast(48.dp).assertIsSelected()
        composeRule.onNodeWithTag("photos_sub_albums").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(PhotosSubTab.Albums, selectedSub)
    }

    @Test
    fun tabletNavRail_rendersAndSwitchesTabsWithAccessibleTargets() {
        var selectedTab = FarTab.Files
        composeRule.setContent {
            FarTheme(mode = ThemeMode.Dark, reduceTransparency = true) {
                val glass = rememberGlass()
                GlassNavRail(
                    glass = glass,
                    selected = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }
        }

        composeRule.onNodeWithTag("nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_files").assertHeightIsAtLeast(48.dp).assertIsSelected()
        composeRule.onNodeWithTag("tab_photos").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(FarTab.Photos, selectedTab)
    }
}
