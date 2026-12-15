package com.melodia.player.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Micro-interaction: the element springs down slightly while pressed and bounces back.
 * Pass the same [source] to the element's clickable/button.
 */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource, pressed: Float = 0.97f): Modifier {
    val enabled = LocalAnimations.current
    val isPressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (enabled && isPressed) pressed else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press-scale"
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * Horizontal page transition. [fraction] = 1 slides a full page, larger values slide a short,
 * subtle distance (used for tabs / sections). Instant when animations are turned off.
 */
fun slideTransition(forward: Boolean, enabled: Boolean, fraction: Int = 5): ContentTransform {
    if (!enabled) return EnterTransition.None togetherWith ExitTransition.None
    val dir = if (forward) 1 else -1
    val exitFraction = if (fraction < 3) 3 else fraction
    return (slideInHorizontally(tween(260)) { full -> full / fraction * dir } + fadeIn(tween(180))) togetherWith
        (slideOutHorizontally(tween(200)) { full -> -(full / exitFraction) * dir } + fadeOut(tween(90)))
}
