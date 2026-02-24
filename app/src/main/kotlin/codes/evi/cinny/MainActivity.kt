package codes.evi.cinny

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.webkit.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val mainUrl = "https://chat.evi.codes"
    private val fallbackUrl = "https://192.168.1.55"
    
    private val PERMISSIONS_REQUEST_CODE = 123

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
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
        
        // Notification Support
        webSettings.setSupportMultipleWindows(true)
        webSettings.javaScriptCanOpenWindowsAutomatically = true
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            webSettings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        }

        // Inject Notification Shim
        webView.addJavascriptInterface(NotificationInterface(this), "AndroidNotification")

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectNotificationShim()
            }
            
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
        
        // Handle incoming intent (for deep links)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun injectNotificationShim() {
        val shim = """
            (function() {
                function shim() {
                    const oldNotification = window.Notification;
                    window.Notification = function(title, options) {
                        AndroidNotification.show(title, options?.body || '');
                        return {
                            close: () => {},
                            onclick: null,
                            onerror: null,
                            onshow: null,
                            addEventListener: () => {},
                            removeEventListener: () => {}
                        };
                    };
                    
                    Object.defineProperty(window.Notification, 'permission', {
                        get: () => 'granted',
                        set: () => {},
                        configurable: true
                    });

                    window.Notification.requestPermission = function(cb) {
                        if (cb) cb('granted');
                        return Promise.resolve('granted');
                    };

                    // Shim navigator.permissions.query
                    if (navigator.permissions && navigator.permissions.query) {
                        const oldQuery = navigator.permissions.query;
                        navigator.permissions.query = function(parameters) {
                            if (parameters && parameters.name === 'notifications') {
                                return Promise.resolve({
                                    state: 'granted',
                                    onchange: null,
                                    addEventListener: () => {},
                                    removeEventListener: () => {}
                                });
                            }
                            return oldQuery.call(navigator.permissions, parameters);
                        };
                    }
                }
                shim();
            })();
        """.trimIndent()
        webView.evaluateJavascript(shim, null)
    }

    class NotificationInterface(private val context: Context) {
        @JavascriptInterface
        fun show(title: String, body: String) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "CinnyNotifications"
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(channelId, "Cinny Messages", NotificationManager.IMPORTANCE_DEFAULT)
                notificationManager.createNotificationChannel(channel)
            }

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(context, 0, intent, 
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)

            val notification = NotificationCompat.Builder(context, channelId)
                .setContentTitle(title)
                .setContentText(body)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            notificationManager.notify(System.currentTimeMillis().toInt(), notification)
        }
    }

    private fun handleIntent(intent: Intent?) {
        val appLinkAction = intent?.action
        val appLinkData = intent?.data
        if (Intent.ACTION_VIEW == appLinkAction && appLinkData != null) {
            webView.loadUrl(appLinkData.toString())
        } else if (webView.url == null) {
            webView.loadUrl(mainUrl)
        }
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
        val permissions = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )
        
        // Android 13+ requires explicit permission for notifications
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        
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
