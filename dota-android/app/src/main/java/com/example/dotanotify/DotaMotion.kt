package com.example.dotanotify

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.Window
import android.view.animation.DecelerateInterpolator

/** Native screen motion, kept independent of network and media loading. */
abstract class MotionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DotaMotion.install(this)
    }

    override fun onResume() {
        super.onResume()
        DotaMotion.install(this)
    }
}

internal object DotaMotion {
    private val easeOut = DecelerateInterpolator(1.7f)

    fun enabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) return false
        return runCatching {
            val r = context.contentResolver
            Settings.Global.getFloat(r, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) > 0f &&
                Settings.Global.getFloat(r, Settings.Global.WINDOW_ANIMATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
    }

    fun install(activity: Activity) {
        val motion = enabled(activity)
        activity.window.setWindowAnimations(if (motion) R.style.DotaWindowMotion else R.style.DotaWindowMotionNone)
        if (Build.VERSION.SDK_INT >= 34) {
            val backdrop = Theme.current(activity).bg
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN,
                if (motion) R.anim.dota_motion_enter else 0,
                if (motion) R.anim.dota_motion_stay else 0, backdrop)
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE,
                if (motion) R.anim.dota_motion_stay else 0,
                if (motion) R.anim.dota_motion_leave else 0, backdrop)
        }
    }

    fun sheet(context: Context, window: Window?) {
        window?.setWindowAnimations(if (enabled(context)) R.style.DotaSheetMotion else R.style.DotaWindowMotionNone)
    }

    fun reveal(view: View, distanceDp: Float = 6f) {
        view.animate().cancel()
        view.alpha = 1f
        view.translationY = 0f
        if (!view.isAttachedToWindow || !enabled(view.context)) return
        view.alpha = .82f
        view.translationY = distanceDp * view.resources.displayMetrics.density
        view.animate().alpha(1f).translationY(0f)
            .setDuration(155)
            .setInterpolator(easeOut)
            .start()
    }
}
