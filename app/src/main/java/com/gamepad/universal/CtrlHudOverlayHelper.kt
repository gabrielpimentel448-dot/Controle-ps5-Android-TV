package com.gamepad.universal

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

object CtrlHudOverlayHelper {

    private fun dp(activity: Activity, v: Int): Int = (v * activity.resources.displayMetrics.density).toInt()

    private fun pillBg(activity: Activity, fill: String, stroke: String) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 99f * activity.resources.displayMetrics.density
        setColor(Color.parseColor(fill))
        setStroke(2, Color.parseColor(stroke))
    }

    fun attach(activity: Activity) {
        val content = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
        if (content.findViewWithTag<LinearLayout>("ctrl_hud_pill") != null) return

        val pill = LinearLayout(activity).apply {
            tag = "ctrl_hud_pill"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg(activity, "#CC0F172A", "#38BDF8")
            setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 12), dp(activity, 4))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = dp(activity, 8) }
        }

        pill.addView(CtrlBrandLogoView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(activity, 24), dp(activity, 24)).apply {
                marginEnd = dp(activity, 6)
            }
        })
        pill.addView(TextView(activity).apply {
            tag = "ctrl_hud_text"
            text = "○ Procurando TV-40..."
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#FDE68A"))
        })
        content.addView(pill)
    }

    @Suppress("DEPRECATION")
    fun markConnected(activity: Activity, tvLabel: String) {
        val content = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
        val pill = content.findViewWithTag<LinearLayout>("ctrl_hud_pill") ?: return
        val tv = content.findViewWithTag<TextView>("ctrl_hud_text") ?: return
        pill.background = pillBg(activity, "#CC064E3B", "#34D399")
        tv.text = "● $tvLabel Conectada"
        tv.setTextColor(Color.WHITE)

        try {
            val vib = activity.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib?.vibrate(VibrationEffect.createOneShot(60L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                vib?.vibrate(60L)
            }
        } catch (_: Exception) {}
    }
}
