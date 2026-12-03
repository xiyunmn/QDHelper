package com.xiyunmn.qdhelper.feature.navigation

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.xiyunmn.qdhelper.config.SettingCollections
import com.xiyunmn.qdhelper.config.SettingsRuntime
import com.xiyunmn.qdhelper.feature.api.runtime.UiFeatureSupport
import com.xiyunmn.qdhelper.foundation.runtime.HostSessionStore
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * 首页右上角入口排序与隐藏：
 * - 枚举根视图内全部 rightIvContainer，避免 Activity 树存在多个 Fragment 时命中旧容器；
 * - 仅隐藏用户配置项，仅恢复本模块主动隐藏过的项，不强制显示宿主原本隐藏的入口；
 * - PreDraw 守卫在发生变更时取消本次过期绘制（有上限保护），避免首帧或异步刷新闪现与位移跳变。
 */
object HomeTopActionCustomization {
    private const val CONTAINER_ID_NAME = "rightIvContainer"
    private const val MAX_CONSECUTIVE_PRE_DRAW_CANCELS = 2
    private val defaultOrder = SettingCollections.HOME_TOP_ACTION_ITEMS.map { it.key }
    private val states = WeakHashMap<ViewGroup, ContainerState>()

    fun shouldBlockGameIcon(context: Context?): Boolean {
        val resolved = context ?: HostSessionStore.contextOrNull()
        return SettingsRuntime.isModuleEnabled(resolved) &&
            "game" in SettingsRuntime.homeTopActionHidden(resolved)
    }

    fun applyHomeTopActionCustom(root: View): Boolean {
        val containers = findAllContainers(root)
        if (containers.isEmpty()) return false
        var changed = false
        containers.forEach { container ->
            changed = applyToContainer(container) || changed
        }
        return changed
    }

    fun closeGuards() {
        val snapshot = synchronized(states) {
            states.values.mapNotNull { it.guard }.also { states.clear() }
        }
        snapshot.forEach { it.detach() }
    }

    private fun applyToContainer(container: ViewGroup): Boolean {
        val context = container.context ?: HostSessionStore.contextOrNull()
        val enabled = SettingsRuntime.isHomeTopActionCustomEnabled(context)
        val items = linkedMapOf(
            "search" to UiFeatureSupport.directChildOf(container, UiFeatureSupport.findChildViewByIdName(container, "ivSearch")),
            "game" to UiFeatureSupport.directChildOf(container, UiFeatureSupport.findChildViewByIdName(container, "ivGame")),
            "more" to UiFeatureSupport.directChildOf(container, UiFeatureSupport.findChildViewByIdName(container, "ivMoreView")),
        )
        if (!enabled) {
            val state = synchronized(states) { states.remove(container) } ?: return false
            state.guard?.detach()
            return restoreContainer(container, items, state)
        }

        val state = synchronized(states) {
            states.getOrPut(container) { ContainerState() }.also { existing ->
                if (existing.guard == null) {
                    existing.guard = ContainerGuard(container).also { it.attach() }
                }
            }
        }
        val orderedKeys = SettingsRuntime.homeTopActionOrder(context)
        val hiddenKeys = SettingsRuntime.homeTopActionHidden(context)
        return applyVisibilityAndOrder(
            container = container,
            items = items,
            orderedKeys = orderedKeys,
            hiddenKeys = hiddenKeys,
            state = state,
        )
    }

    private fun restoreContainer(
        container: ViewGroup,
        items: Map<String, View?>,
        state: ContainerState,
    ): Boolean {
        var changed = false
        items.forEach { (key, view) ->
            val snapshot = state.hiddenSnapshots.remove(key) ?: return@forEach
            if (view != null && snapshot.viewRef.get() === view && view.visibility == View.GONE &&
                snapshot.previousVisibility != View.GONE
            ) {
                view.visibility = snapshot.previousVisibility
                changed = true
            }
        }
        state.hiddenSnapshots.clear()
        if (state.reordered) {
            changed = reorderChildren(container, defaultOrder, items) || changed
            state.reordered = false
        }
        return changed
    }

    private fun applyVisibilityAndOrder(
        container: ViewGroup,
        items: Map<String, View?>,
        orderedKeys: List<String>,
        hiddenKeys: Set<String>,
        state: ContainerState,
    ): Boolean {
        var changed = false
        items.forEach { (key, view) ->
            if (view == null) return@forEach
            if (key in hiddenKeys) {
                val existing = state.hiddenSnapshots[key]
                if (view.visibility != View.GONE) {
                    if (existing == null || existing.viewRef.get() !== view) {
                        state.hiddenSnapshots[key] = HiddenViewSnapshot(WeakReference(view), view.visibility)
                    }
                    view.visibility = View.GONE
                    changed = true
                } else if (existing != null && existing.viewRef.get() !== view) {
                    // Host replaced the view with an already-GONE instance; drop stale snapshot.
                    state.hiddenSnapshots.remove(key)
                }
            } else {
                val snapshot = state.hiddenSnapshots.remove(key)
                if (snapshot != null && snapshot.viewRef.get() === view && view.visibility == View.GONE &&
                    snapshot.previousVisibility != View.GONE
                ) {
                    view.visibility = snapshot.previousVisibility
                    changed = true
                }
            }
        }
        val needsCustomOrder = orderedKeys != defaultOrder
        if (needsCustomOrder || state.reordered) {
            val reordered = reorderChildren(container, orderedKeys, items)
            if (reordered) changed = true
            state.reordered = needsCustomOrder
        }
        return changed
    }

    private fun reorderChildren(
        container: ViewGroup,
        orderedKeys: List<String>,
        items: Map<String, View?>,
    ): Boolean {
        val desired = orderedKeys.mapNotNull { items[it] }
        if (desired.isEmpty()) return false
        val currentOrder = (0 until container.childCount).map(container::getChildAt)
        val nextOrder = buildList(currentOrder.size) {
            addAll(desired)
            currentOrder.forEach { child ->
                if (child !in desired) add(child)
            }
        }
        if (currentOrder == nextOrder) return false
        val params = nextOrder.associateWith { it.layoutParams }
        nextOrder.forEach { if (it.parent === container) container.removeView(it) }
        nextOrder.forEach { container.addView(it, params[it]) }
        return true
    }

    private fun findAllContainers(root: View): List<ViewGroup> {
        val id = root.resources.getIdentifier(CONTAINER_ID_NAME, "id", root.context.packageName)
        if (id == 0) return emptyList()
        val result = ArrayList<ViewGroup>(2)
        collectContainers(root, id, result)
        return result
    }

    private fun collectContainers(view: View, targetId: Int, out: MutableList<ViewGroup>) {
        if (view.id == targetId && view is ViewGroup) {
            out.add(view)
            return
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                collectContainers(view.getChildAt(index), targetId, out)
            }
        }
    }

    private data class HiddenViewSnapshot(
        val viewRef: WeakReference<View>,
        val previousVisibility: Int,
    )

    private class ContainerState {
        val hiddenSnapshots = mutableMapOf<String, HiddenViewSnapshot>()
        var reordered: Boolean = false
        var guard: ContainerGuard? = null
    }

    private class ContainerGuard(container: ViewGroup) :
        ViewTreeObserver.OnPreDrawListener,
        View.OnAttachStateChangeListener {
        private val ref = WeakReference(container)
        @Volatile private var detached = false
        private var consecutiveCancels = 0

        fun attach() {
            val view = ref.get() ?: return
            view.addOnAttachStateChangeListener(this)
            val vto = view.viewTreeObserver
            if (vto.isAlive) vto.addOnPreDrawListener(this)
        }

        fun detach() {
            if (detached) return
            detached = true
            val view = ref.get() ?: return
            runCatching {
                view.removeOnAttachStateChangeListener(this)
                val vto = view.viewTreeObserver
                if (vto.isAlive) vto.removeOnPreDrawListener(this)
            }
        }

        override fun onPreDraw(): Boolean {
            val container = ref.get()
            if (detached || container == null) {
                detach()
                return true
            }
            val changed = applyToContainer(container)
            if (changed && consecutiveCancels < MAX_CONSECUTIVE_PRE_DRAW_CANCELS) {
                consecutiveCancels++
                return false
            }
            consecutiveCancels = 0
            return true
        }

        override fun onViewAttachedToWindow(v: View) {
            if (detached) return
            val vto = v.viewTreeObserver
            if (vto.isAlive) {
                vto.removeOnPreDrawListener(this)
                vto.addOnPreDrawListener(this)
            }
            (v as? ViewGroup)?.let(::applyToContainer)
        }

        override fun onViewDetachedFromWindow(v: View) {
            consecutiveCancels = 0
            val vto = v.viewTreeObserver
            if (vto.isAlive) vto.removeOnPreDrawListener(this)
        }
    }
}
