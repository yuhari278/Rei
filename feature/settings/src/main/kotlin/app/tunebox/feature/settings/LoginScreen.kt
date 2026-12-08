package app.tunebox.feature.settings

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.AccountRepository
import app.tunebox.core.data.AuthCredentials
import app.tunebox.core.innertube.YouTubeAuth
import app.tunebox.core.ui.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

sealed interface LoginState {
    data object Browsing : LoginState
    data object Checking : LoginState
    data object Done : LoginState
    data class Failed(val message: String) : LoginState
}

class LoginViewModel(private val accounts: AccountRepository) : ViewModel() {
    private val _state = MutableStateFlow<LoginState>(LoginState.Browsing)
    val state: StateFlow<LoginState> = _state.asStateFlow()

    fun onSignedIn(credentials: AuthCredentials) {
        if (_state.value != LoginState.Browsing) return
        _state.value = LoginState.Checking
        viewModelScope.launch {
            _state.value = try {
                accounts.signIn(credentials)
                LoginState.Done
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LoginState.Failed(e.message ?: "Sign-in failed")
            }
        }
    }

    fun retry() {
        _state.value = LoginState.Browsing
    }
}

private const val SIGN_IN_URL = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"
private const val MUSIC_ORIGIN = "https://music.youtube.com"

/** Reads the session's IDs from the page's config; returns JSON or null. */
private const val READ_CONFIG_JS =
    "(function(){try{return JSON.stringify({v:ytcfg.get('VISITOR_DATA'),d:ytcfg.get('DATASYNC_ID')});}catch(e){return null;}})()"

/**
 * Google's own sign-in page in a WebView. The user types their password into Google's
 * page; the app never sees it. Once the page lands on music.youtube.com signed in, the
 * site's cookies and session IDs are handed to [LoginViewModel].
 */
@Composable
fun LoginScreen(
    onClose: () -> Unit,
    viewModel: LoginViewModel = org.koin.compose.viewmodel.koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state) {
        if (state == LoginState.Done) onClose()
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Close")
            }
            Text("Sign in to YouTube Music", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
        }
        when (val current = state) {
            LoginState.Browsing -> SignInPage(onSignedIn = viewModel::onSignedIn)
            LoginState.Checking, LoginState.Done -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is LoginState.Failed -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Text(current.message, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
                Button(onClick = viewModel::retry, modifier = Modifier.padding(top = 16.dp)) { Text("Try again") }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SignInPage(onSignedIn: (AuthCredentials) -> Unit) {
    var progress by remember { mutableStateOf(0f) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    DisposableEffect(Unit) {
        onDispose { webView?.destroy() }
    }
    // The page ends above the keyboard, so the WebView scrolls the field into view by itself;
    // otherwise Android pans the window while the page scrolls too, and the page jumps.
    Box(Modifier.fillMaxSize().imePadding()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            progress = 0.1f
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            progress = 1f
                            if (url == null || Uri.parse(url).host != "music.youtube.com") return
                            val cookie = CookieManager.getInstance().getCookie(MUSIC_ORIGIN) ?: return
                            if (!YouTubeAuth.isSignedIn(cookie)) return
                            view.evaluateJavascript(READ_CONFIG_JS) { result ->
                                val config = parseConfig(result)
                                onSignedIn(
                                    AuthCredentials(
                                        cookie = cookie,
                                        visitorData = config?.get("v").stringOrNull(),
                                        dataSyncId = config?.get("d").stringOrNull(),
                                    ),
                                )
                            }
                        }
                    }
                    webChromeClient = object : android.webkit.WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            progress = newProgress / 100f
                        }
                    }
                    webView = this
                    // Start from a clean slate, so an old or half-finished sign-in can't leak in.
                    CookieManager.getInstance().removeAllCookies { loadUrl(SIGN_IN_URL) }
                }
            },
        )
        // Over the page, not above it: showing and hiding it would shift the page.
        if (progress < 1f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    }
}

/** evaluateJavascript returns the JS string JSON-encoded: "\"{...}\"" or "null". */
private fun parseConfig(result: String?): JsonObject? = runCatching {
    val inner = (Json.parseToJsonElement(result ?: return null) as? JsonPrimitive)?.contentOrNull ?: return null
    Json.parseToJsonElement(inner).jsonObject
}.getOrNull()

private fun kotlinx.serialization.json.JsonElement?.stringOrNull(): String? =
    (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
