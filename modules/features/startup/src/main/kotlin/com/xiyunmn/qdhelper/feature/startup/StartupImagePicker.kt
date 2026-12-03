package com.xiyunmn.qdhelper.feature.startup

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.xiyunmn.qdhelper.config.SettingIds
import com.xiyunmn.qdhelper.config.SettingsRuntime
import com.xiyunmn.qdhelper.feature.api.runtime.FeatureHooks
import com.xiyunmn.qdhelper.hook.concurrency.ManagedExecutor
import com.xiyunmn.qdhelper.shared.io.OemFilePickerLauncher
import com.xiyunmn.qdhelper.shared.ui.UiColors
import com.xiyunmn.qdhelper.shared.ui.allowDisplayCutoutCompat
import com.xiyunmn.qdhelper.shared.ui.applySystemBarsAppearance
import com.xiyunmn.qdhelper.shared.ui.disableSystemBarContrastCompat
import com.xiyunmn.qdhelper.shared.ui.dp
import com.xiyunmn.qdhelper.shared.ui.installModuleWatermark
import com.xiyunmn.qdhelper.shared.ui.rounded
import com.xiyunmn.qdhelper.shared.ui.roundedWithBorder
import com.xiyunmn.qdhelper.shared.ui.safeAreaCompat
import com.xiyunmn.qdhelper.shared.ui.setDecorFitsSystemWindowsCompat
import com.xiyunmn.qdhelper.shared.ui.setPressedAlpha
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 相册选图作为启动图：SAF 选图（零权限）→ 交互裁剪/旋转对话框 → 落地为模块私有 JPEG →
 * 写入相册启动图专用键（[SettingIds.KEY_LOCAL_SPLASH_IMAGE_PATH]）为本地绝对路径并互斥开启
 * 「相册启动图」开关（自动关闭自定义直链/官方）→ 触发后台同步到宿主启动图缓存。
 *
 * 结果回收依赖宿主 Activity 的 onActivityResult（[StartupFeature] 里 hook 后转发到 [handleActivityResult]）。
 */
object StartupImagePicker {
    const val REQUEST_CODE = 0x514449
    private const val GLASS_BAR_FILL = 0xBD202127.toInt()
    private const val GLASS_BAR_BORDER = 0x33FFFFFF
    private const val SUBTLE_BUTTON_FILL = 0x1FFFFFFF

    private val IMAGE_MIME_TYPES = arrayOf("image/jpeg", "image/png", "image/webp")
    private val worker = ManagedExecutor("feature.startup.image-picker", "QDHelper-StartupCrop")
    private val main = Handler(Looper.getMainLooper())

    fun open(activity: Activity) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_MIME_TYPES, IMAGE_MIME_TYPES)
            putExtra(Intent.EXTRA_TITLE, "选择启动图，建议竖版 1080×2400")
            putExtra("android.content.extra.SHOW_ADVANCED", true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (!OemFilePickerLauncher.startActivityForResult(activity, intent, REQUEST_CODE)) {
            Toast.makeText(activity, "无法打开图片选择器", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * 清除相册启动图：删除模块私有目录里落地的选图文件，清空相册图路径键并关闭相册图开关。
     */
    fun clear(activity: Activity) {
        val context = activity.applicationContext ?: activity
        StartupImageProcessor.pruneOldPicks(context, keep = null)
        SettingsRuntime.putString(context, SettingIds.KEY_LOCAL_SPLASH_IMAGE_PATH, "")
        SettingsRuntime.putBoolean(context, SettingIds.KEY_LOCAL_SPLASH_IMAGE_ENABLED, false)
        FeatureHooks.i("StartupImagePicker: cleared local splash image")
    }

    fun handleActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != REQUEST_CODE) return false
        if (resultCode != Activity.RESULT_OK) return true
        val uri = data?.data
        if (uri == null) {
            Toast.makeText(activity, "未获取到图片", Toast.LENGTH_SHORT).show()
            return true
        }
        showCropDialog(activity, uri)
        return true
    }

    private fun showCropDialog(activity: Activity, uri: Uri) {
        if (activity.isFinishing || activity.isDestroyed) return
        UiColors.refresh(activity)
        val brandColor = UiColors.Brand
        val appContext = activity.applicationContext ?: activity
        val dismissed = AtomicBoolean(false)
        var working: Bitmap? = null
        var busy = true

        val dialog = Dialog(activity, android.R.style.Theme_Material_NoActionBar)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
        }
        root.installModuleWatermark(darkSurface = true)

        val cropView = StartupCropView(activity)
        val cropParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        root.addView(cropView, cropParams)

        val loadingOverlay = FrameLayout(activity).apply {
            setBackgroundColor(0x70000000)
            isClickable = true
            isFocusable = true
            addView(
                ProgressBar(activity).apply {
                    indeterminateTintList = ColorStateList.valueOf(brandColor)
                },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
            )
        }
        root.addView(loadingOverlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        lateinit var rotateBtn: TextView
        lateinit var confirmBtn: TextView

        fun setBusyState(nextBusy: Boolean) {
            busy = nextBusy
            loadingOverlay.visibility = if (nextBusy) View.VISIBLE else View.GONE
            val ready = !nextBusy && working != null && working?.isRecycled == false
            rotateBtn.isEnabled = ready
            rotateBtn.alpha = if (ready) 1f else 0.45f
            confirmBtn.isEnabled = ready
            confirmBtn.alpha = if (ready) 1f else 0.45f
        }

        val bottomBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedWithBorder(GLASS_BAR_FILL, GLASS_BAR_BORDER, 22, activity)
            elevation = activity.dp(8).toFloat()
            val hPad = activity.dp(10)
            val vPad = activity.dp(8)
            setPadding(hPad, vPad, hPad, vPad)

            val cancelBtn = barButton(activity, "取消", SUBTLE_BUTTON_FILL, 0xFFE4E4E7.toInt(), false) {
                dialog.dismiss()
            }
            rotateBtn = barButton(activity, "旋转 90°", SUBTLE_BUTTON_FILL, Color.WHITE, false) {
                val source = working ?: return@barButton
                if (busy || source.isRecycled) return@barButton
                setBusyState(true)
                val accepted = worker.execute {
                    val rotated = runCatching { StartupImageProcessor.rotate90(source) }.getOrNull()
                    main.post {
                        if (dismissed.get() || !dialog.isShowing) {
                            if (rotated != null && rotated !== source && !rotated.isRecycled) rotated.recycle()
                            if (!source.isRecycled) source.recycle()
                            if (working === source) working = null
                            return@post
                        }
                        if (rotated != null) {
                            working = rotated
                            cropView.setBitmap(rotated)
                            if (rotated !== source && !source.isRecycled) source.recycle()
                        } else {
                            Toast.makeText(activity, "旋转图片失败", Toast.LENGTH_SHORT).show()
                        }
                        setBusyState(false)
                    }
                }
                if (!accepted) setBusyState(false)
            }
            confirmBtn = barButton(activity, "使用", brandColor, Color.WHITE, true) {
                val source = working
                val rect = cropView.cropRectInBitmap()
                if (busy || rect == null || source == null || source.isRecycled) {
                    Toast.makeText(activity, "裁剪区域无效", Toast.LENGTH_SHORT).show()
                    return@barButton
                }
                setBusyState(true)
                val accepted = worker.execute {
                    val saved = runCatching { StartupImageProcessor.cropAndSave(appContext, source, rect) }.getOrNull()
                    if (saved != null) {
                        StartupImageProcessor.pruneOldPicks(appContext, keep = saved)
                        SettingsRuntime.putString(appContext, SettingIds.KEY_LOCAL_SPLASH_IMAGE_PATH, saved.absolutePath)
                        SettingsRuntime.putExclusiveSplashToggle(appContext, SettingIds.KEY_LOCAL_SPLASH_IMAGE_ENABLED, true)
                        FeatureHooks.i("StartupImagePicker: saved custom splash to ${saved.absolutePath}")
                        StartupImageAutoSync.schedule(appContext)
                    }
                    main.post {
                        if (dismissed.get() || !dialog.isShowing) {
                            if (!source.isRecycled) source.recycle()
                            if (working === source) working = null
                            return@post
                        }
                        if (saved == null) {
                            setBusyState(false)
                            Toast.makeText(activity, "保存启动图失败", Toast.LENGTH_SHORT).show()
                        } else {
                            setBusyState(false)
                            Toast.makeText(activity, "已设为启动图，正在同步", Toast.LENGTH_SHORT).show()
                            dialog.dismiss()
                        }
                    }
                }
                if (!accepted) {
                    setBusyState(false)
                    Toast.makeText(activity, "保存未启动，请重试", Toast.LENGTH_SHORT).show()
                }
            }

            addView(cancelBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = activity.dp(8) })
            addView(rotateBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = activity.dp(8) })
            addView(confirmBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        val barParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM,
        ).apply {
            marginStart = activity.dp(14)
            marginEnd = activity.dp(14)
            bottomMargin = activity.dp(14)
        }
        root.addView(bottomBar, barParams)

        root.setOnApplyWindowInsetsListener { _, insets ->
            val safe = insets.safeAreaCompat()
            (bottomBar.layoutParams as? FrameLayout.LayoutParams)?.let { params ->
                params.bottomMargin = safe.bottom + activity.dp(14)
                params.marginStart = safe.left + activity.dp(14)
                params.marginEnd = safe.right + activity.dp(14)
                bottomBar.layoutParams = params
            }
            cropView.setPadding(safe.left, safe.top + activity.dp(8), safe.right, safe.bottom + activity.dp(84))
            insets
        }

        dialog.setContentView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        dialog.setOnDismissListener {
            dismissed.set(true)
            cropView.setBitmap(null)
            // If a worker task is still reading `working`, defer recycle until its main-thread completion callback.
            if (!busy) {
                working?.let { bmp -> if (!bmp.isRecycled) bmp.recycle() }
                working = null
            }
        }
        dialog.setOnShowListener {
            dialog.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.BLACK))
                setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                val hostAttrs = activity.window.attributes
                if (hostAttrs.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) {
                    addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                if (hostAttrs.screenBrightness in 0f..1f) {
                    attributes = attributes.apply { screenBrightness = hostAttrs.screenBrightness }
                }
                @Suppress("DEPRECATION")
                run {
                    statusBarColor = Color.TRANSPARENT
                    navigationBarColor = Color.TRANSPARENT
                }
                allowDisplayCutoutCompat()
                setDecorFitsSystemWindowsCompat(false)
                disableSystemBarContrastCompat()
                applySystemBarsAppearance(light = false)
            }
            root.requestApplyInsets()
        }
        dialog.setCancelable(true)
        setBusyState(true)
        dialog.show()

        val accepted = worker.execute {
            val decoded = runCatching { StartupImageProcessor.decodeCorrected(appContext, uri) }.getOrNull()
            main.post {
                if (dismissed.get() || !dialog.isShowing) {
                    decoded?.let { if (!it.isRecycled) it.recycle() }
                    return@post
                }
                if (decoded == null) {
                    Toast.makeText(activity, "无法读取该图片", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    return@post
                }
                working = decoded
                cropView.setBitmap(decoded)
                setBusyState(false)
            }
        }
        if (!accepted) {
            Toast.makeText(activity, "无法读取该图片", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
    }

    private fun barButton(
        context: Context,
        text: String,
        fillColor: Int,
        textColor: Int,
        bold: Boolean,
        onClick: () -> Unit,
    ): TextView {
        return TextView(context).apply {
            this.text = text
            setTextColor(textColor)
            textSize = 14f
            if (bold) typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minHeight = context.dp(42)
            background = rounded(fillColor, 14, context)
            setPadding(context.dp(10), context.dp(10), context.dp(10), context.dp(10))
            isClickable = true
            setPressedAlpha()
            setOnClickListener { onClick() }
        }
    }
}
