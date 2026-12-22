package com.smartwardrobe.app.ui

import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/**
 * 轻量的入场动画：淡入 + 轻微上移，按顺序错峰播放，让页面有呼吸感。
 */
object Reveal {

    fun stagger(
        views: List<View>,
        startDelay: Long = 0L,
        interval: Long = 45L,
        offsetDp: Float = 14f,
        duration: Long = 260L,
        scaleFrom: Float = 1f
    ) {
        views.forEachIndexed { index, view ->
            play(view, startDelay + index * interval, offsetDp, duration, scaleFrom)
        }
    }

    fun play(
        view: View,
        startDelay: Long = 0L,
        offsetDp: Float = 14f,
        duration: Long = 260L,
        scaleFrom: Float = 1f
    ) {
        val density = view.resources.displayMetrics.density
        view.animate().cancel()
        view.alpha = 0f
        view.translationY = offsetDp * density
        if (scaleFrom != 1f) {
            view.scaleX = scaleFrom
            view.scaleY = scaleFrom
        }
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(startDelay)
            .setDuration(duration)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    /** 图标点击的回弹效果。 */
    fun bounce(view: View) {
        view.animate().cancel()
        view.scaleX = 0.82f
        view.scaleY = 0.82f
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(260L)
            .setInterpolator(OvershootInterpolator(2.6f))
            .start()
    }
}
