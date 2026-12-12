package com.xiyunmn.qdhelper.feature.api.runtime

import android.view.View
import android.webkit.WebView
import com.xiyunmn.qdhelper.host.api.symbol.HostSymbols.Classes
import java.lang.reflect.Method

object BrowserPages {
    fun callbacks(primary: Method): List<Method> {
        val loader = primary.declaringClass.classLoader ?: return listOf(primary)
        return listOfNotNull(primary, callback(loader, Classes.QD_BROWSER_PROXY_FRAGMENT, primary.name))
    }

    fun hookFinished(module: HookModule, loader: ClassLoader, feature: String, id: String, after: (Any?, String?) -> Unit): Boolean {
        val primary = callback(loader, Classes.QD_BROWSER_FRAGMENT, "onPageFinished") ?: return false
        return callbacks(primary).count { method ->
            FeatureHooks.hookAfter(module, method, feature, "$id.${method.declaringClass.name}") { chain, _ ->
                after(chain.thisObject, chain.getArg(0) as? String)
            }
        } > 0
    }

    private fun callback(loader: ClassLoader, owner: String, name: String): Method? {
        val type = FeatureHooks.findClassOrNull(owner, loader) ?: return null
        return FeatureHooks.findDeclaredMethodOrNull(type, name, String::class.java)?.takeIf { it.returnType == Void.TYPE }
    }

    fun systemView(view: View): WebView? = (view as? WebView)?.takeIf { it.javaClass.name == Classes.QD_SYSTEM_WEBVIEW }
}
