package com.xiyunmn.qdhelper.shared.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.min

data class ModuleDialogColors(
    val surface: Int,
    val text: Int,
    val muted: Int,
    val accent: Int,
    val border: Int,
    val night: Boolean,
)

/** Shows the unified 24dp confirmation surface shared by native feature panels. */
fun showModuleConfirmDialog(
    activity: Activity,
    title: String,
    message: String,
    confirmText: String = "确认",
    destructive: Boolean = false,
    colorsOverride: ModuleDialogColors? = null,
    onConfirm: () -> Unit,
): Dialog? {
    if (activity.isFinishing || activity.isDestroyed) return null
    val colors = colorsOverride ?: run {
        UiColors.refresh(activity)
        ModuleDialogColors(
            surface = UiColors.Card,
            text = UiColors.Text,
            muted = UiColors.Muted,
            accent = UiColors.Brand,
            border = UiColors.Divider,
            night = UiColors.IsNight,
        )
    }
    val confirmAccent = if (destructive) {
        if (colors.night) 0xFFFF4F70.toInt() else 0xFFEC2450.toInt()
    } else {
        colors.accent
    }
    val cancelFill = Color.argb(if (colors.night) 24 else 14, Color.red(colors.text), Color.green(colors.text), Color.blue(colors.text))
    val confirmFill = Color.argb(if (colors.night) 46 else 30, Color.red(confirmAccent), Color.green(confirmAccent), Color.blue(confirmAccent))
    val borderColor = Color.argb(if (colors.night) 88 else 96, Color.red(colors.border), Color.green(colors.border), Color.blue(colors.border))

    val dialog = Dialog(activity)
    val root = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedWithBorder(colors.surface, borderColor, MODULE_DIALOG_CORNER_RADIUS_DP, activity)
        elevation = activity.dp(8).toFloat()
        setPadding(activity.dp(20), activity.dp(20), activity.dp(20), activity.dp(18))
        addView(TextView(activity).apply {
            text = title
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colors.text)
            includeFontPadding = false
        })
        addView(ScrollView(activity).apply {
            isFillViewport = false
            overScrollMode = ScrollView.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(TextView(activity).apply {
                text = message
                textSize = 14f
                setTextColor(colors.muted)
                includeFontPadding = false
                setLineSpacing(activity.dp(3).toFloat(), 1f)
                setPadding(0, activity.dp(10), 0, activity.dp(16))
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(activity).apply {
                text = "取消"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                minHeight = activity.dp(44)
                setPadding(activity.dp(12), activity.dp(10), activity.dp(12), activity.dp(10))
                setTextColor(colors.text)
                background = rounded(cancelFill, 12, activity)
                isClickable = true
                setPressedAlpha()
                setOnClickListener { dialog.dismiss() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = activity.dp(10)
            })
            addView(TextView(activity).apply {
                text = confirmText
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                minHeight = activity.dp(44)
                setPadding(activity.dp(12), activity.dp(10), activity.dp(12), activity.dp(10))
                setTextColor(confirmAccent)
                background = rounded(confirmFill, 12, activity)
                isClickable = true
                setPressedAlpha()
                setOnClickListener {
                    onConfirm()
                    dialog.dismiss()
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    dialog.setContentView(root)
    root.installModuleWatermark()
    dialog.setCanceledOnTouchOutside(true)
    dialog.window?.let { window ->
        val windowWidth = if (android.os.Build.VERSION.SDK_INT >= 30) {
            activity.windowManager.currentWindowMetrics.bounds.width()
        } else activity.resources.displayMetrics.widthPixels
        val width = min(windowWidth - activity.dp(32), activity.dp(460))
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        if (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        window.attributes = window.attributes.apply {
            screenBrightness = activity.window.attributes.screenBrightness
            dimAmount = .22f
            windowAnimations = android.R.style.Animation_Dialog
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.applySystemBarsAppearance(!colors.night)
        window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        window.setGravity(Gravity.CENTER)
    }
    dialog.show()
    return dialog
}
