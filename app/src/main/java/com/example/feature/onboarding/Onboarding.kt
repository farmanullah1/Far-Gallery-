package com.example.feature.onboarding

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.brand.FarLogo
import com.example.ui.glass.GlassKind
import com.example.ui.glass.editorialBackdrop
import com.example.ui.glass.glass
import com.example.ui.glass.rememberGlass
import com.example.ui.theme.FarMotion
import com.example.ui.theme.FarSpacing
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.LocalSemanticColors
import kotlinx.coroutines.launch

/**
 * Three pages. No permission dialog appears until the user taps a button on page 3.
 * onFullAccess   -> request READ_MEDIA_* (+ VISUAL_USER_SELECTED on 34+) / READ_EXTERNAL_STORAGE on 30-32
 * onSelectedOnly -> launch Photo Picker / Visual User Selected access flow
 * onSkip         -> enter the app with "No access" state (friendly empty Library)
 */
@Composable
fun OnboardingScreen(
    onFullAccess: () -> Unit,
    onSelectedOnly: () -> Unit,
    onSkip: () -> Unit,
) {
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    val glass = rememberGlass()
    val reduced = LocalReducedMotion.current
    Box(
        Modifier
            .fillMaxSize()
            .editorialBackdrop()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .padding(horizontal = FarSpacing.screenPadding, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val semantic = LocalSemanticColors.current
                    when (page) {
                        0 -> Box(
                            Modifier
                                .glass(glass, RoundedCornerShape(36.dp), GlassKind.Chip)
                                .padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            FarLogo(size = 128.dp)
                        }
                        1 -> Box(
                            Modifier
                                .widthIn(max = 264.dp)
                                .fillMaxWidth()
                                .height(172.dp)
                                .glass(glass, RoundedCornerShape(26.dp), GlassKind.Chip)
                                .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(26.dp))
                                .padding(6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(R.drawable.img_onboarding_camera),
                                contentDescription = stringResource(R.string.onboarding_title_2),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)),
                            )
                        }
                        else -> Box(
                            Modifier
                                .widthIn(max = 264.dp)
                                .fillMaxWidth()
                                .height(172.dp)
                                .glass(glass, RoundedCornerShape(26.dp), GlassKind.Chip)
                                .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(26.dp))
                                .padding(6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(R.drawable.img_onboarding_privacy),
                                contentDescription = stringResource(R.string.onboarding_title_3),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)),
                            )
                        }
                    }
                    Text(
                        text = when (page) {
                            0 -> stringResource(R.string.onboarding_title_1)
                            1 -> stringResource(R.string.onboarding_title_2)
                            else -> stringResource(R.string.onboarding_title_3)
                        },
                        modifier = Modifier.padding(top = 28.dp),
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = when (page) {
                            0 -> stringResource(R.string.onboarding_body_1)
                            1 -> stringResource(R.string.onboarding_body_2)
                            else -> stringResource(R.string.onboarding_body_3)
                        },
                        modifier = Modifier.padding(top = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                Modifier.padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) { i ->
                    val active = i == pager.currentPage
                    val pillWidth by animateDpAsState(
                        targetValue = if (active) 24.dp else 8.dp,
                        animationSpec = FarMotion.spatial(reduced),
                        label = "onbIndicator$i",
                    )
                    Box(
                        Modifier
                            .width(pillWidth)
                            .height(8.dp)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                                CircleShape,
                            )
                    )
                }
            }
            if (pager.currentPage < 2) {
                Button(
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("onboarding_continue_button"),
                ) { Text(stringResource(R.string.onboarding_continue)) }
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("onboarding_skip_button"),
                ) { Text(stringResource(R.string.onboarding_skip)) }
            } else {
                Button(
                    onClick = onFullAccess,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("onboarding_full_access_button"),
                ) { Text(stringResource(R.string.onboarding_allow_full)) }
                OutlinedButton(
                    onClick = onSelectedOnly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("onboarding_selected_only_button"),
                ) { Text(stringResource(R.string.onboarding_choose_selected)) }
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("onboarding_skip_now_button"),
                ) { Text(stringResource(R.string.onboarding_skip_now)) }
            }
        }
    }
}
