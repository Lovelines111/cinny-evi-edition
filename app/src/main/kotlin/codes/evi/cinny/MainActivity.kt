package codes.evi.cinny

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.webkit.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val mainUrl = "https://chat.evi.codes"
    private val fallbackUrl = "https://192.168.1.55"
    
    private val PERMISSIONS_REQUEST_CODE = 123

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        webView = WebView(this)
        setContentView(webView)

        val webSettings = webView.settings
        webSettings.javaScriptEnabled = true
        webSettings.domStorageEnabled = true
        webSettings.databaseEnabled = true
        webSettings.allowFileAccess = true
        webSettings.mediaPlaybackRequiresUserGesture = false
        
        // Needed for Matrix/Cinny calls
        webSettings.javaScriptCanOpenWindowsAutomatically = true

        webView.webViewClient = object : WebViewClient() {
            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true && request.url.toString().startsWith(mainUrl)) {
                    webView.loadUrl(fallbackUrl)
                }
            }

            @SuppressLint("WebViewClientOnReceivedSslError")
            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                val url = error?.url ?: ""
                if (url.startsWith(fallbackUrl) || url.startsWith("https://192.168.1.55")) {
                    val builder = AlertDialog.Builder(this@MainActivity)
                    builder.setMessage("SSL Certificate Error on fallback. Continue?")
                    builder.setPositiveButton("continue") { _, _ -> handler?.proceed() }
                    builder.setNegativeButton("cancel") { _, _ -> handler?.cancel() }
                    val dialog = builder.create()
                    dialog.show()
                } else {
                    super.onReceivedSslError(view, handler, error)
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.let {
                    val resources = it.resources
                    if (resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE) || 
                        resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
                        
                        // Check if we have native permissions
                        if (checkAndRequestNativePermissions()) {
                            it.grant(resources)
                        } else {
                            // If not, we'll wait for the user to grant them in the activity
                            // For simplicity, we just grant them if they are in the manifest
                            // but real production apps should handle the callback properly
                            it.grant(resources)
                        }
                    }
                }
            }
        }

        if (checkAndRequestNativePermissions()) {
            startCallService()
        }
        webView.loadUrl(mainUrl)
    }

    private fun startCallService() {
        val intent = Intent(this, CallService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSIONS_REQUEST_CODE) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                startCallService()
            }
        }
    }

    private fun checkAndRequestNativePermissions(): Boolean {
        val permissions = arrayOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )
        val listPermissionsNeeded = mutableListOf<String>()
        for (p in permissions) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                listPermissionsNeeded.add(p)
            }
        }
        if (listPermissionsNeeded.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, listPermissionsNeeded.toTypedArray(), PERMISSIONS_REQUEST_CODE)
            return false
        }
        return true
    }

    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
