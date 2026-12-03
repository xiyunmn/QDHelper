package com.xiyunmn.qdhelper.feature.navigation

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import com.xiyunmn.qdhelper.config.SettingsRuntime
import com.xiyunmn.qdhelper.feature.api.runtime.ActivityLifecycleCallbacks
import com.xiyunmn.qdhelper.feature.api.runtime.FeatureHooks
import com.xiyunmn.qdhelper.feature.api.runtime.FeatureResources
import com.xiyunmn.qdhelper.feature.api.runtime.HookModule
import com.xiyunmn.qdhelper.feature.api.runtime.InstallableFeature
import com.xiyunmn.qdhelper.feature.api.runtime.UiFeatureSupport
import com.xiyunmn.qdhelper.foundation.identity.OwnerId
import com.xiyunmn.qdhelper.foundation.runtime.HostSessionStore
import com.xiyunmn.qdhelper.host.api.symbol.HostSymbols
import java.lang.reflect.Method
import java.util.WeakHashMap

object NavigationCustomizationFeature : InstallableFeature {
    override val name: String = "NavigationCustomizationFeature"
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val subscriptions = mutableListOf<AutoCloseable>()
    private val blockedGameIconFragments = WeakHashMap<Any, Boolean>()
    @Volatile
    private var updateGameIconMethod: Method? = null

    init {
        FeatureResources.register("navigation-customization") {
            synchronized(subscriptions) {
                subscriptions.forEach { runCatching(it::close) }
                subscriptions.clear()
            }
            synchronized(blockedGameIconFragments) {
                blockedGameIconFragments.clear()
            }
            updateGameIconMethod = null
            mainHandler.removeCallbacksAndMessages(null)
            if (Looper.myLooper() == Looper.getMainLooper()) {
                BottomTabCleaner.closeLayouts()
                HomeTopActionCustomization.closeGuards()
            } else {
                mainHandler.post {
                    BottomTabCleaner.closeLayouts()
                    HomeTopActionCustomization.closeGuards()
                }
            }
        }
    }

    override fun install(
        module: HookModule,
        classLoader: ClassLoader,
        processName: String,
        phase: String,
    ) {
        var installedHooks = 0
        // Install lightweight bookshelf hooks before bottom-tab resolver hooks so top-right
        // customization is active before the first bookshelf frame renders.
        installedHooks += installBookshelfFragmentHooks(module, classLoader, phase)
        installedHooks += BottomTabCleaner.install(module, classLoader, phase)
        subscribeActivityCallbacks()
        ActivityLifecycleCallbacks.currentActivities().forEach { activity ->
            activity.runOnUiThread { applyIfMainActivity(activity) }
        }
        FeatureHooks.i(
            "Navigation customization phase finished: phase=$phase, process=$processName, installedHooks=$installedHooks",
        )
    }

    private fun installBookshelfFragmentHooks(
        module: HookModule,
        classLoader: ClassLoader,
        phase: String,
    ): Int {
        val clazz = FeatureHooks.findClassOrNull(HostSymbols.Classes.BOOKSHELF_REBORN_FRAGMENT, classLoader)
        if (clazz == null) {
            FeatureHooks.w("Navigation bookshelf top-action hooks skipped: class not found, phase=$phase")
            return 0
        }
        var installedHooks = 0
        val onViewCreated = FeatureHooks.findDeclaredMethodOrNull(clazz, "onViewCreated", View::class.java, Bundle::class.java)
        if (onViewCreated != null) {
            installedHooks += UiFeatureSupport.installAfter(
                module = module,
                id = "ui.navigation.bookshelf.topActions.onViewCreated",
                method = onViewCreated,
                hookId = "qdhelper.ui.navigation_bookshelf_top_actions_on_view_created",
                phase = phase,
            ) { chain, _ ->
                val root = (chain.args.getOrNull(0) as? View) ?: UiFeatureSupport.rootViewOf(chain.thisObject)
                root?.let(HomeTopActionCustomization::applyHomeTopActionCustom) == true
            }
        } else {
            FeatureHooks.w("Navigation bookshelf hook missing: onViewCreated(View, Bundle), phase=$phase")
        }

        val onViewInject = FeatureHooks.findDeclaredMethodOrNull(clazz, "onViewInject", View::class.java)
        if (onViewInject != null) {
            installedHooks += UiFeatureSupport.installAfter(
                module = module,
                id = "ui.navigation.bookshelf.topActions.onViewInject",
                method = onViewInject,
                hookId = "qdhelper.ui.navigation_bookshelf_top_actions_on_view_inject",
                phase = phase,
            ) { chain, _ ->
                val root = (chain.args.getOrNull(0) as? View) ?: UiFeatureSupport.rootViewOf(chain.thisObject)
                root?.let(HomeTopActionCustomization::applyHomeTopActionCustom) == true
            }
        } else {
            FeatureHooks.w("Navigation bookshelf hook missing: onViewInject(View), phase=$phase")
        }

        val updateGameIcon = FeatureHooks.findDeclaredMethodOrNull(clazz, "updateGameIcon")
        if (updateGameIcon != null) {
            updateGameIcon.isAccessible = true
            updateGameIconMethod = updateGameIcon
            installedHooks += UiFeatureSupport.installAround(
                module = module,
                id = "ui.navigation.bookshelf.topActions.updateGameIcon",
                method = updateGameIcon,
                hookId = "qdhelper.ui.navigation_bookshelf_top_actions_update_game_icon",
                phase = phase,
            ) { chain ->
                val fragment = chain.thisObject
                val root = UiFeatureSupport.rootViewOf(fragment)
                val context = root?.context ?: HostSessionStore.contextOrNull()
                if (HomeTopActionCustomization.shouldBlockGameIcon(context)) {
                    if (fragment != null) {
                        synchronized(blockedGameIconFragments) {
                            blockedGameIconFragments[fragment] = true
                        }
                    }
                    root?.let(HomeTopActionCustomization::applyHomeTopActionCustom)
                    return@installAround null
                }
                if (fragment != null) {
                    synchronized(blockedGameIconFragments) {
                        blockedGameIconFragments.remove(fragment)
                    }
                }
                val result = chain.proceed()
                if (SettingsRuntime.isHomeTopActionCustomEnabled(context)) {
                    root?.let(HomeTopActionCustomization::applyHomeTopActionCustom)
                }
                result
            }
        } else {
            FeatureHooks.w("Navigation bookshelf hook missing: updateGameIcon(), phase=$phase")
        }
        return installedHooks
    }

    fun applyFromSettings(activity: Activity) {
        applyFromOwner(activity)
    }

    private fun subscribeActivityCallbacks() {
        synchronized(subscriptions) {
            if (subscriptions.isNotEmpty()) return
            ActivityLifecycleCallbacks.subscribe(
                owner = OwnerId("navigation"),
                id = "qdhelper.ui.activity_apply_on_create",
                created = ::applyIfMainActivity,
            )?.let(subscriptions::add)
            ActivityLifecycleCallbacks.subscribe(
                owner = OwnerId("navigation"),
                id = "qdhelper.ui.activity_apply_on_resume",
                resumed = ::applyIfMainActivity,
            )?.let(subscriptions::add)
            ActivityLifecycleCallbacks.subscribe(
                owner = OwnerId("navigation"),
                id = "qdhelper.ui.activity_apply_on_focus",
                windowFocusChanged = { activity, hasFocus -> if (hasFocus) applyIfMainActivity(activity) },
            )?.let(subscriptions::add)
        }
    }

    private fun applyIfMainActivity(activity: Activity) {
        if (activity.javaClass.name == HostSymbols.Classes.MAIN_GROUP_ACTIVITY) {
            applyFromOwner(activity)
        }
    }

    private fun applyFromOwner(owner: Any?): Boolean {
        val root = UiFeatureSupport.rootViewOf(owner) ?: return false
        scheduleApplyIfNeeded(root)
        return apply(root)
    }

    private fun scheduleApplyIfNeeded(root: View) {
        val context = root.context ?: HostSessionStore.contextOrNull()
        if (!SettingsRuntime.isHomeTopActionCustomEnabled(context) &&
            !SettingsRuntime.isBottomTabCustomEnabled(context) &&
            !SettingsRuntime.isBottomTabHideActivityEnabled(context) &&
            !SettingsRuntime.isBottomTabRedDotHidden(context) &&
            !SettingsRuntime.isAccountTabRedDotHidden(context)
        ) {
            return
        }
        root.post { apply(root) }
        mainHandler.postDelayed({ apply(root) }, 300L)
        mainHandler.postDelayed({ apply(root) }, 1_200L)
    }

    private fun apply(root: View): Boolean {
        var changed = BottomTabCleaner.refreshVisibleBadges(root)
        changed = HomeTopActionCustomization.applyHomeTopActionCustom(root) || changed
        restoreBlockedGameIconsIfNeeded(root.context)
        changed = BottomTabCleaner.applyBottomTabCustom(root) || changed
        return changed
    }

    private fun restoreBlockedGameIconsIfNeeded(context: android.content.Context?) {
        if (HomeTopActionCustomization.shouldBlockGameIcon(context)) return
        val method = updateGameIconMethod ?: return
        val pending = synchronized(blockedGameIconFragments) {
            if (blockedGameIconFragments.isEmpty()) return
            blockedGameIconFragments.keys.toList().also { blockedGameIconFragments.clear() }
        }
        pending.forEach { fragment ->
            val root = UiFeatureSupport.rootViewOf(fragment) ?: return@forEach
            if (!root.isAttachedToWindow) return@forEach
            runCatching { method.invoke(fragment) }
        }
    }
}
