package cfd.invokeil.mail.ui.components

import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

import android.annotation.SuppressLint
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.unit.dp

/**
 * Locked-down email HTML renderer (plan §11): JS off, file/content access off,
 * remote images BLOCKED by default with the "Images blocked — Load images"
 * notice bar (§09); link taps confirm before leaving the app. Plain-text
 * fallback when there is no HTML.
 */
@Composable
fun ImagesBlockedNotice(imagesBlocked: Boolean, onLoad: () -> Unit, alwaysAllowed: Boolean = false) {
    val x = LocalDaklyExtraColors.current
    if (!imagesBlocked || alwaysAllowed) return
    Row(
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(x.surfaceSunken)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(IconsDakly.image, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            "Images blocked for privacy",
            style = MaterialTheme.typography.labelMedium,
            color = x.textSecondary,
        )
        Spacer(Modifier.weight(1f))
        Text(
            "Load images",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = x.accentSolid,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable { onLoad() }
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun EmailWebView(
    html: String?,
    plainText: String,
    imagesBlocked: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var pendingLink by remember { mutableStateOf<String?>(null) }
    val blocked = remember(html) { mutableStateOf(imagesBlocked) }

    if (pendingLink != null) {
        AlertDialog(
            onDismissRequest = { pendingLink = null },
            title = { Text("Open link?") },
            text = { Text("This link goes to:\n${pendingLink?.take(200) ?: ""}") },
            confirmButton = {
                TextButton(onClick = {
                    pendingLink?.let { url ->
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    }
                    pendingLink = null
                }) { Text("Open") }
            },
            dismissButton = { TextButton(onClick = { pendingLink = null }) { Text("Cancel") } },
        )
    }

    fun buildContent(): String {
        val body = html ?: plainText.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>")
        return """
            <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width, initial-scale=1">
            <style>
              body { font-family: sans-serif; font-size: 15px; line-height: 1.55; margin: 0; padding: 4px 2px; color: #0B0D10; }
              a { color: #0A5AF6; }
              img, video { max-width: 100% !important; height: auto; }
              table { max-width: 100%; }
              blockquote { border-left: 3px solid #E7E9ED; margin: 0; padding-left: 10px; color: #6B7280; }
              pre { white-space: pre-wrap; word-wrap: break-word; }
            </style></head><body>$body</body></html>
        """.trimIndent()
    }

    val content = remember(html, plainText) { buildContent() }
    val blockedNow = blocked.value

    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentHeight(),
        factory = { ctx ->
            WebView(ctx).apply {
                configureDaklyWebView(this, blockedNow, onLink = { pendingLink = it })
                loadDataWithBaseURL(null, content, "text/html", "utf-8", null)
            }
        },
        update = { view ->
            view.tag = blockedNow
        },
    )
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureDaklyWebView(view: WebView, imagesBlocked: Boolean, onLink: (String) -> Unit) {
    view.settings.javaScriptEnabled = false
    view.settings.allowFileAccess = false
    view.settings.allowContentAccess = false
    view.settings.loadsImagesAutomatically = true
    view.settings.loadWithOverviewMode = true
    view.settings.useWideViewPort = true
    view.isVerticalScrollBarEnabled = false
    view.setBackgroundColor(android.graphics.Color.TRANSPARENT)
    view.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, url: String): Boolean {
            if (url.startsWith("http://") || url.startsWith("https://")) onLink(url)
            return true
        }

        override fun shouldInterceptRequest(view: WebView?, request: android.webkit.WebResourceRequest?): WebResourceResponse? {
            val u = request?.url ?: return null
            if (request.isForMainFrame) return null
            val s = u.scheme ?: return null
            if (s == "http" || s == "https") {
                if (imagesBlocked) {
                    val ext = u.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
                    val looksLikeImage = ext in listOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "ico") ||
                        (request.requestHeaders?.get("Accept")?.contains("image") == true)
                    if (looksLikeImage) {
                        return WebResourceResponse("image/png", "UTF-8", java.io.ByteArrayInputStream(ByteArray(0)))
                    }
                }
            }
            return null
        }
    }
}
