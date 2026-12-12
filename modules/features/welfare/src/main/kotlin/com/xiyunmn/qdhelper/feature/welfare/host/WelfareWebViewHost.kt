package com.xiyunmn.qdhelper.feature.welfare.host

import android.view.View
import com.xiyunmn.qdhelper.feature.api.runtime.BrowserPages
import com.xiyunmn.qdhelper.feature.api.runtime.FeatureHooks
import com.xiyunmn.qdhelper.foundation.runtime.HostSessionStore
import com.xiyunmn.qdhelper.host.api.reflection.HostAccess
import com.xiyunmn.qdhelper.host.api.symbol.HostSymbols
import com.xiyunmn.qdhelper.host.api.target.HostTargetResolver
import com.xiyunmn.qdhelper.host.api.target.TargetKey
import com.xiyunmn.qdhelper.host.api.target.WelfareTargetKeys
import java.lang.reflect.Method
import java.lang.reflect.Proxy

internal class WelfareWebViewHost(private val methods: Map<TargetKey.MethodTarget, Method>) {
    private val direct = methods.getValue(WelfareTargetKeys.browserWebView)
    private val proxy = direct.declaringClass.classLoader?.let { loader ->
        FeatureHooks.findClassOrNull(HostSymbols.Classes.QD_BROWSER_PROXY_FRAGMENT, loader)
    }?.let { FeatureHooks.findDeclaredMethodOrNull(it, direct.name) }
    private val unwrap = proxy?.let { FeatureHooks.findDeclaredMethodOrNull(it.returnType, "getView") }
        ?.takeIf { it.returnType == View::class.java }

    fun webView(fragment: Any?): View? {
        val view = when {
            direct.declaringClass.isInstance(fragment) -> FeatureHooks.invoke(direct, fragment)
            proxy != null && unwrap != null && proxy.declaringClass.isInstance(fragment) ->
                FeatureHooks.invoke(proxy, fragment)?.let { FeatureHooks.invoke(unwrap, it) }
            else -> null
        }
        return (view as? View)?.takeIf(::isWebView)
    }
    fun isWebView(view: View): Boolean = BrowserPages.systemView(view) != null ||
        methods.getValue(WelfareTargetKeys.webViewUrl).declaringClass.isInstance(view)

    fun url(view: View): String? {
        BrowserPages.systemView(view)?.let { return runCatching { it.url }.getOrNull() }
        return FeatureHooks.invoke(methods.getValue(WelfareTargetKeys.webViewUrl), view) as? String
    }

    fun evaluate(view: View, script: String, callback: (String?) -> Unit): Boolean {
        BrowserPages.systemView(view)?.let { return runCatching { it.evaluateJavascript(script, callback) }.isSuccess }
        val method = methods.getValue(WelfareTargetKeys.webViewEvaluate)
        val callbackType = method.parameterTypes[1]
        val proxy = Proxy.newProxyInstance(callbackType.classLoader, arrayOf(callbackType)) { instance, member, args ->
            when (member.name) {
                "onReceiveValue" -> { callback(args?.firstOrNull() as? String); null }
                "equals" -> instance === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(instance)
                "toString" -> "WelfarePageReceipt"
                else -> null
            }
        }
        return FeatureHooks.invokeResult(method, view, script, proxy) is HostAccess.Value
    }

    companion object {
        fun resolve(classLoader: ClassLoader): WelfareWebViewHost? {
            val keys = setOf(WelfareTargetKeys.browserWebView, WelfareTargetKeys.webViewUrl, WelfareTargetKeys.webViewEvaluate)
            val methods = keys.mapNotNull { key ->
                HostTargetResolver.resolveMethod(HostSessionStore.contextOrNull(), classLoader, HostSessionStore.processName, key)
                    ?.let { key to it }
            }.toMap()
            if (methods.size != keys.size) {
                FeatureHooks.w("Welfare popup WebView unavailable: resolved=${methods.size}/${keys.size}")
                return null
            }
            return WelfareWebViewHost(methods)
        }
    }
}
