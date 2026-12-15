package cfd.invokeil.mail.ui.components

import android.graphics.drawable.Animatable
import androidx.appcompat.widget.AppCompatImageView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cfd.invokeil.mail.R
import kotlinx.coroutines.delay

/**
 * The animated dakly-loader (exact asset; CSS keyframes recreated as AVD).
 * Plays wherever a long-running loading moment needs the brand (First Sync).
 */
@Composable
fun AnimatedDaklyLoader(modifier: Modifier = Modifier, sizeDp: Int = 160) {
    Box(modifier = modifier.size(sizeDp.dp), contentAlignment = Alignment.Center) {
        AndroidView(
            modifier = Modifier.size(sizeDp.dp),
            factory = { ctx ->
                AppCompatImageView(ctx).apply {
                    setImageResource(R.drawable.dakly_loader)
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                }
            },
            update = { view ->
                (view.drawable as? Animatable)?.let {
                    if (!it.isRunning) it.start()
                }
            },
        )
    }
}

/**
 * Minimal, restrained splash overlay: pure #05070D canvas with only the
 * animated Dakly loader centered (no glow orbs, no taglines, no clutter).
 */
@Composable
fun DaklySplashOverlay(
    visible: Boolean,
    onFinished: () -> Unit,
) {
    var entered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        entered = true
        delay(1050)
        onFinished()
    }

    val scale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.9f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "splashScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "splashAlpha",
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(300, easing = FastOutSlowInEasing)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF05070D)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .scale(scale)
                    .alpha(alpha),
            ) {
                AnimatedDaklyLoader(sizeDp = 164)
            }
        }
    }
}
