package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import com.example.ai.v2.NetworkFeature
import com.example.ai.v2.NetworkGate
import java.io.ByteArrayInputStream
import java.util.Locale

/**
 * Hardened offline-only [WebViewAssetLoader] configuration for Sarah AI's D3/SVG visualizations.
 * Zero external CDN fetches or `file://` access are permitted: only bundled assets under
 * `https://appassets.androidplatform.net/assets/...` are served.
 */
object OfflineAssetWebViewSupport {
    const val APP_ASSETS_DOMAIN = "appassets.androidplatform.net"
    const val APP_ASSETS_BASE_URL = "https://$APP_ASSETS_DOMAIN/assets/"

    fun createAssetLoader(context: Context): WebViewAssetLoader {
        return WebViewAssetLoader.Builder()
            .setDomain(APP_ASSETS_DOMAIN)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context.applicationContext))
            .build()
    }

    fun blockedResponse(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "UTF-8",
        403,
        "Blocked",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0))
    )

    fun interceptAssetUri(assetLoader: WebViewAssetLoader, uri: Uri?): WebResourceResponse {
        val host = uri?.host?.lowercase(Locale.US)
        val scheme = uri?.scheme?.lowercase(Locale.US)
        if (scheme != "https" || host != APP_ASSETS_DOMAIN) {
            return blockedResponse()
        }
        val response = assetLoader.shouldInterceptRequest(uri) ?: return blockedResponse()
        if (response.statusCode == 0) {
            response.setStatusCodeAndReasonPhrase(200, "OK")
        }
        return response
    }

    fun createOfflineClient(
        context: Context,
        onPageReady: (WebView?) -> Unit
    ): OfflineAssetWebViewClient {
        return OfflineAssetWebViewClient(
            assetLoader = createAssetLoader(context),
            onPageReady = onPageReady
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureOfflineOnly(
        webView: WebView,
        client: OfflineAssetWebViewClient
    ) {
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.settings.blockNetworkLoads = true
        webView.webViewClient = client
    }

    /**
     * Gate helper for the interactive Research Browser WebView inside WorkspaceScreen.
     */
    fun checkResearchBrowserRequest(
        uri: Uri?,
        networkGate: NetworkGate = NetworkGate.shared
    ): WebResourceResponse? {
        val scheme = uri?.scheme?.lowercase(Locale.US)
        if (scheme != "http" && scheme != "https") {
            return blockedResponse()
        }
        if (networkGate.isLocalOnly || !networkGate.checkAllowed(NetworkFeature.WEB)) {
            return blockedResponse()
        }
        return null
    }
}

class OfflineAssetWebViewClient(
    private val assetLoader: WebViewAssetLoader,
    private val onPageReady: (WebView?) -> Unit
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse {
        return OfflineAssetWebViewSupport.interceptAssetUri(assetLoader, request?.url)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        onPageReady(view)
    }
}
