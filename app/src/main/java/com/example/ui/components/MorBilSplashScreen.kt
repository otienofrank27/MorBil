package com.example.ui.components

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.MorBilBgPrimary
import com.example.ui.theme.MorBilBgSecondary
import com.example.ui.theme.MorBilBlue
import com.example.ui.theme.MorBilBorderSubtle
import com.example.ui.theme.MorBilSky
import com.example.ui.theme.MorBilTextPrimary
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val MorBilTealAccent = Color(0xFF00D5BE)
private val SplashEaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

internal object SplashTimingSpec {
    const val NORMAL_HOLD_MS = 2900L
    const val REDUCED_MOTION_HOLD_MS = 850L
    const val LETTER_START_DELAY_MS = 380L
    const val LETTER_STAGGER_MS = 95L
    const val LOADER_REVEAL_DELAY_MS = 960L
    const val EXIT_FADE_MS = 420
    const val AUTH_ENTER_MS = 460

    fun holdDurationMillis(reduceMotion: Boolean): Long =
        if (reduceMotion) REDUCED_MOTION_HOLD_MS else NORMAL_HOLD_MS

    fun canAdvance(minimumElapsed: Boolean, sessionRestoreComplete: Boolean): Boolean =
        minimumElapsed && sessionRestoreComplete
}

@Composable
internal fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) { isReducedMotionEnabled(context) }
}

internal fun isReducedMotionEnabled(context: Context): Boolean {
    val scale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }.getOrDefault(1f)
    val animatorsDisabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        !ValueAnimator.areAnimatorsEnabled()
    } else {
        false
    }
    return scale <= 0f || animatorsDisabled
}

@Composable
fun MorBilSplashScreen(
    readyToProceed: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = rememberReducedMotionEnabled()
    val currentOnFinished by rememberUpdatedState(onFinished)

    var minimumElapsed by remember { mutableStateOf(false) }
    var dispatchedFinish by remember { mutableStateOf(false) }

    val letters = remember { "MorBil".toList() }
    val logoAlpha = remember(reduceMotion) { Animatable(if (reduceMotion) 1f else 0f) }
    val logoScale = remember(reduceMotion) { Animatable(if (reduceMotion) 1f else 0.72f) }
    val glowAlpha = remember(reduceMotion) { Animatable(if (reduceMotion) 0.75f else 0f) }
    val loaderAlpha = remember(reduceMotion) { Animatable(if (reduceMotion) 1f else 0f) }
    val letterProgress = remember(reduceMotion) {
        List(letters.size) { Animatable(if (reduceMotion) 1f else 0f) }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "morbilSplashAmbient")
    val glowPulse by if (reduceMotion) {
        remember { mutableStateOf(0.8f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = 0.68f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "splashGlowPulse",
        )
    }

    val loaderSweep by if (reduceMotion) {
        remember { mutableStateOf(0.5f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "splashLoaderSweep",
        )
    }

    LaunchedEffect(reduceMotion) {
        minimumElapsed = false
        if (reduceMotion) {
            delay(SplashTimingSpec.holdDurationMillis(reduceMotion = true))
            minimumElapsed = true
            return@LaunchedEffect
        }

        launch {
            logoAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
            )
        }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 760, easing = SplashEaseOutExpo),
            )
        }
        launch {
            delay(180L)
            glowAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing),
            )
        }
        launch {
            delay(SplashTimingSpec.LETTER_START_DELAY_MS)
            letterProgress.forEachIndexed { index, animatable ->
                launch {
                    delay(index * SplashTimingSpec.LETTER_STAGGER_MS)
                    animatable.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 360, easing = SplashEaseOutExpo),
                    )
                }
            }
        }
        launch {
            delay(SplashTimingSpec.LOADER_REVEAL_DELAY_MS)
            loaderAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
            )
        }

        delay(SplashTimingSpec.holdDurationMillis(reduceMotion = false))
        minimumElapsed = true
    }

    LaunchedEffect(minimumElapsed, readyToProceed) {
        if (!dispatchedFinish && SplashTimingSpec.canAdvance(minimumElapsed, readyToProceed)) {
            dispatchedFinish = true
            currentOnFinished()
        }
    }

    val density = LocalDensity.current
    val letterRisePx = with(density) { 14.dp.toPx() }
    val loaderRisePx = with(density) { 8.dp.toPx() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(MorBilBgSecondary, MorBilBgPrimary)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("morbil_splash_screen"),
        contentAlignment = Alignment.Center,
    ) {
        val minDimension = minOf(maxWidth, maxHeight)
        val logoSize = (minDimension * 0.24f).coerceIn(84.dp, 114.dp)
        val glowBoxSize = logoSize * 2.15f
        val loaderWidth = (maxWidth * 0.34f).coerceIn(116.dp, 168.dp)
        val wordmarkFontSize = if (maxWidth >= 600.dp) 42.sp else 36.sp
        val letterCornerPx = with(density) { 26.dp.toPx() }

        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        MorBilTealAccent.copy(alpha = 0.09f * glowAlpha.value * glowPulse),
                        MorBilBlue.copy(alpha = 0.11f * glowAlpha.value),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.45f),
                    radius = size.minDimension * 0.62f,
                ),
                radius = size.minDimension * 0.62f,
                center = Offset(size.width * 0.5f, size.height * 0.45f),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.size(glowBoxSize),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = glowAlpha.value
                            val pulseScale = 0.94f + 0.08f * glowPulse
                            scaleX = pulseScale
                            scaleY = pulseScale
                        },
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                MorBilTealAccent.copy(alpha = 0.34f * glowPulse),
                                MorBilSky.copy(alpha = 0.18f * glowPulse),
                                MorBilBlue.copy(alpha = 0.08f),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = size.minDimension * 0.5f,
                        ),
                        center = center,
                        radius = size.minDimension * 0.5f,
                    )

                    val ringSize = logoSize.toPx() * 1.14f
                    val topLeft = Offset(
                        x = (size.width - ringSize) / 2f,
                        y = (size.height - ringSize) / 2f,
                    )
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                MorBilTealAccent.copy(alpha = 0.52f * glowPulse),
                                MorBilSky.copy(alpha = 0.30f),
                                MorBilBlue.copy(alpha = 0.42f),
                            )
                        ),
                        topLeft = topLeft,
                        size = Size(ringSize, ringSize),
                        cornerRadius = CornerRadius(letterCornerPx, letterCornerPx),
                        style = Stroke(width = 1.25.dp.toPx()),
                    )
                }

                Image(
                    painter = painterResource(id = R.drawable.morbil_logo),
                    contentDescription = stringResource(R.string.splash_logo_cd),
                    modifier = Modifier
                        .size(logoSize)
                        .graphicsLayer {
                            alpha = logoAlpha.value
                            scaleX = logoScale.value
                            scaleY = logoScale.value
                        }
                        .testTag("morbil_splash_logo"),
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .clearAndSetSemantics {
                        contentDescription = "MorBil"
                    }
                    .testTag("morbil_splash_title"),
            ) {
                letters.forEachIndexed { index, ch ->
                    val progress = letterProgress[index].value
                    Text(
                        text = ch.toString(),
                        style = TextStyle(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = wordmarkFontSize,
                            lineHeight = wordmarkFontSize * 1.15f,
                            letterSpacing = (-0.5).sp,
                        ),
                        color = MorBilTextPrimary,
                        modifier = Modifier.graphicsLayer {
                            alpha = progress
                            translationY = (1f - progress) * letterRisePx
                            val charScale = 0.88f + 0.12f * progress
                            scaleX = charScale
                            scaleY = charScale
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(26.dp))

            SplashSubtleLoader(
                width = loaderWidth,
                sweepFraction = loaderSweep,
                reduceMotion = reduceMotion,
                modifier = Modifier
                    .graphicsLayer {
                        alpha = loaderAlpha.value
                        translationY = (1f - loaderAlpha.value) * loaderRisePx
                    }
                    .testTag("morbil_splash_loader"),
            )
        }
    }
}

@Composable
private fun SplashSubtleLoader(
    width: androidx.compose.ui.unit.Dp,
    sweepFraction: Float,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .width(width)
            .height(3.5.dp)
            .clip(CircleShape)
            .background(MorBilBorderSubtle),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(50)),
        ) {
            if (reduceMotion) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(MorBilTealAccent, MorBilSky, MorBilBlue),
                    ),
                    size = Size(size.width * 0.55f, size.height),
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                )
            } else {
                val indicatorWidth = size.width * 0.42f
                val startX = (sweepFraction * size.width) - (indicatorWidth / 2f)
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            MorBilTealAccent.copy(alpha = 0.9f),
                            MorBilSky,
                            MorBilBlue.copy(alpha = 0.85f),
                            Color.Transparent,
                        ),
                        startX = startX,
                        endX = startX + indicatorWidth,
                    ),
                    topLeft = Offset(startX, 0f),
                    size = Size(indicatorWidth, size.height),
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                )
            }
        }
    }
}
