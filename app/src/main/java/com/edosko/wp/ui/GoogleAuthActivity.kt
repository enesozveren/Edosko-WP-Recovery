package com.edosko.wp.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.edosko.wp.SessionHolder
import com.edosko.wp.auth.CookieExtractor
import com.edosko.wp.auth.GpsOAuthClient
import com.edosko.wp.auth.TokenStore
import com.edosko.wp.databinding.ActivityGoogleAuthBinding
import com.edosko.wp.model.RecoveryState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GoogleAuthActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGoogleAuthBinding
    private val cookieExtractor = CookieExtractor()
    private val gpsOAuth = GpsOAuthClient()
    private val tokenStore by lazy { TokenStore(this) }
    private var authInProgress = false
    private var desktopMode = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGoogleAuthBinding.inflate(layoutInflater)
        setContentView(binding.root)

        CookieManager.getInstance().setAcceptCookie(true)
        setupWebView()
        loadEmbeddedSetup()

        binding.buttonManualSubmit.setOnClickListener {
            val token = binding.editManualToken.text?.toString()?.trim().orEmpty()
            if (token.isNotBlank()) finishAuth(token)
        }

        binding.buttonDesktopMode.setOnClickListener {
            desktopMode = !desktopMode
            setupWebView()
            loadEmbeddedSetup()
            Toast.makeText(this, com.edosko.wp.R.string.auth_desktop_toggled, Toast.LENGTH_SHORT).show()
        }

        binding.webView.setOnLongClickListener {
            binding.manualTokenPanel.visibility = View.VISIBLE
            true
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        binding.webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            userAgentString = if (desktopMode) DESKTOP_UA else MOBILE_UA
        }
        binding.webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
            override fun onPageFinished(view: WebView?, url: String?) {
                tryCompleteAuth()
            }
        }
    }

    private fun loadEmbeddedSetup() {
        authInProgress = false
        binding.webView.loadUrl("https://accounts.google.com/EmbeddedSetup")
    }

    private fun tryCompleteAuth() {
        if (authInProgress) return
        val oauth = cookieExtractor.extractOAuthToken() ?: return
        finishAuth(oauth)
    }

    private fun finishAuth(oauthToken: String) {
        if (authInProgress) return
        authInProgress = true
        binding.webView.isEnabled = false
        lifecycleScope.launch {
            try {
                val master = withContext(Dispatchers.IO) {
                    gpsOAuth.exchangeToken(SessionHolder.email, oauthToken, SessionHolder.androidId)
                }
                withContext(Dispatchers.IO) {
                    gpsOAuth.getAuthToken(master, SessionHolder.androidId)
                }
                tokenStore.saveMasterToken(SessionHolder.email, master, SessionHolder.androidId)
                CookieManager.getInstance().removeAllCookies(null)

                SessionHolder.recoveryState = RecoveryState(
                    email = SessionHolder.email,
                    androidId = SessionHolder.androidId
                )
                Toast.makeText(this@GoogleAuthActivity, com.edosko.wp.R.string.auth_success, Toast.LENGTH_SHORT).show()
                startActivity(Intent(this@GoogleAuthActivity, BackupSelectActivity::class.java))
                finish()
            } catch (e: Exception) {
                authInProgress = false
                binding.webView.isEnabled = true
                binding.manualTokenPanel.visibility = View.VISIBLE
                Toast.makeText(
                    this@GoogleAuthActivity,
                    getString(com.edosko.wp.R.string.auth_failed, e.message ?: "?"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    companion object {
        private const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36"
    }
}
