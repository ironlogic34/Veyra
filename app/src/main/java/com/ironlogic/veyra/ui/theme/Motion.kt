package com.ironlogic.veyra.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import com.ironlogic.veyra.data.AppSettings
import com.ironlogic.veyra.data.MotionStyle
import com.ironlogic.veyra.data.PageTransition
import com.ironlogic.veyra.data.SplashStyle
import com.ironlogic.veyra.data.TouchEffect

/**
 * The app's animation personality, chosen in Settings > Motion. Components ask for a spec here
 * instead of hard-coding one, so one switch changes how the whole app moves.
 */
object Motion {
    /** Set once by the ViewModel before any UI is drawn. */
    var settings: AppSettings? = null

    val style: MotionStyle get() = settings?.motionStyle ?: MotionStyle.Smooth
    val touch: TouchEffect get() = settings?.touchEffect ?: TouchEffect.Water
    val page: PageTransition get() = settings?.pageTransition ?: PageTransition.Slide
    val splash: SplashStyle get() = settings?.splashStyle ?: SplashStyle.Classic
    val haptics: Boolean get() = settings?.haptics ?: true

    /** Movement and size changes: springs that settle like Apple's UI. */
    fun <T> spatial(): FiniteAnimationSpec<T> = when (style) {
        MotionStyle.Smooth -> spring(dampingRatio = 0.86f, stiffness = 380f)
        MotionStyle.Snappy -> spring(dampingRatio = 1f, stiffness = 900f)
        MotionStyle.Bouncy -> spring(dampingRatio = 0.55f, stiffness = 420f)
        MotionStyle.Minimal -> tween(durationMillis = 70)
    }

    /** Fades and other effects that should never overshoot. */
    fun <T> effects(): FiniteAnimationSpec<T> = tween(
        durationMillis = when (style) {
            MotionStyle.Smooth -> 240
            MotionStyle.Snappy -> 140
            MotionStyle.Bouncy -> 240
            MotionStyle.Minimal -> 60
        },
        easing = FastOutSlowInEasing,
    )

    /** How long full-page slides take (swipe-back release and page push). */
    val pageMillis: Int
        get() = when (style) {
            MotionStyle.Smooth -> 340
            MotionStyle.Snappy -> 220
            MotionStyle.Bouncy -> 400
            MotionStyle.Minimal -> 90
        }

    /** Scale a press gives a button; 1 = no change. */
    val pressScale: Float
        get() = when (style) {
            MotionStyle.Smooth -> 0.94f
            MotionStyle.Snappy -> 0.96f
            MotionStyle.Bouncy -> 0.90f
            MotionStyle.Minimal -> 1f
        }
}
