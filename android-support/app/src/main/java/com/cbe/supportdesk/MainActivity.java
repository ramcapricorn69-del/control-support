package com.cbe.supportdesk;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {
    private static final int REQ_RUNTIME_PERMS = 5101;
    private static final int REQ_WEB_MIC_PERM = 5102;
    public static volatile boolean isActivityForeground = false;
    private static volatile MainActivity activeInstance = null;

    private WebView webView;
    private PermissionRequest pendingWebPermissionRequest;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activeInstance = this;

        int bgColor = Color.parseColor("#0B1420");
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(bgColor);
            getWindow().setNavigationBarColor(bgColor);
        }

        webView = new WebView(this);
        webView.setLayoutParams(new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        webView.setBackgroundColor(bgColor);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(false);
        s.setTextZoom(100);
        s.setMediaPlaybackRequiresUserGesture(false);

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                if (request == null) return;
                String host = request.getOrigin() != null ? request.getOrigin().getHost() : "";
                boolean trusted = "appassets.androidplatform.net".equals(host)
                    || "localhost".equals(host)
                    || "127.0.0.1".equals(host)
                    || (host != null && (host.endsWith(".run.app") || host.endsWith(".vercel.app") || host.endsWith(".netlify.app")));
                if (!trusted) {
                    try {
                        request.deny();
                    } catch (Throwable ignored) {}
                    return;
                }
                String[] reqResources = request.getResources() != null ? request.getResources() : new String[0];
                final List<String> missing = new ArrayList<>();
                boolean wantsAudio = false;
                boolean wantsVideo = false;
                for (String res : reqResources) {
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) wantsAudio = true;
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)) wantsVideo = true;
                }
                if (Build.VERSION.SDK_INT >= 23) {
                    if (wantsAudio && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        missing.add(Manifest.permission.RECORD_AUDIO);
                    }
                    if (wantsVideo && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                        missing.add(Manifest.permission.CAMERA);
                    }
                }
                if (!missing.isEmpty()) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pendingWebPermissionRequest = request;
                            requestPermissions(missing.toArray(new String[0]), REQ_WEB_MIC_PERM);
                        }
                    });
                } else {
                    final List<String> granted = new ArrayList<>();
                    if (wantsAudio) granted.add(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
                    if (wantsVideo) granted.add(PermissionRequest.RESOURCE_VIDEO_CAPTURE);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                if (!granted.isEmpty()) {
                                    request.grant(granted.toArray(new String[0]));
                                } else {
                                    request.grant(request.getResources());
                                }
                            } catch (Throwable ignored) {}
                        }
                    });
                }
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri url = request != null ? request.getUrl() : null;
                if (url == null) return super.shouldInterceptRequest(view, request);
                String host = url.getHost();
                if ("appassets.androidplatform.net".equals(host) || "localhost".equals(host) || "127.0.0.1".equals(host)) {
                    String reqPath = url.getPath();
                    if (reqPath != null && reqPath.startsWith("/api/")) {
                        Map<String, String> headers = new HashMap<>();
                        headers.put("Cache-Control", "no-store");
                        byte[] okBytes = "{\"ok\":true,\"offline\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                        return new WebResourceResponse("application/json", "UTF-8", 200, "OK", headers, new ByteArrayInputStream(okBytes));
                    }
                    WebResourceResponse localResp = openLocalAssetResponse(reqPath != null ? reqPath : "/support");
                    if (localResp != null) return localResp;
                    Map<String, String> headers = new HashMap<>();
                    headers.put("Cache-Control", "no-store");
                    return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", headers, new ByteArrayInputStream(new byte[0]));
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri url = request != null ? request.getUrl() : null;
                if (url == null) return false;
                String host = url.getHost();
                if ("appassets.androidplatform.net".equals(host) || "localhost".equals(host) || "127.0.0.1".equals(host)) {
                    return false;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, url));
                    return true;
                } catch (Throwable ignored) {
                    return false;
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                dispatchPendingCallActionIfPresent();
            }

            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (webView != null) {
                                webView.loadUrl("https://appassets.androidplatform.net/support");
                            }
                        } catch (Throwable ignored) {}
                    }
                });
                return true;
            }
        });

        AndroidSupportBridge bridge = new AndroidSupportBridge();
        webView.addJavascriptInterface(bridge, "AndroidSupport");
        webView.addJavascriptInterface(bridge, "RamAudioBridge");
        webView.addJavascriptInterface(bridge, "Android");

        setContentView(webView);
        handleLaunchIntent(getIntent());
        webView.loadUrl("https://appassets.androidplatform.net/support");

        requestInitialPermissions();
        if (!SupportStore.getSavedSessionToken(this).isEmpty()) {
            SupportStore.startSyncService(this);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent);
        dispatchPendingCallActionIfPresent();
    }

    private void dispatchPendingCallActionIfPresent() {
        if (webView == null) return;
        webView.post(new Runnable() {
            @Override
            public void run() {
                try {
                    webView.evaluateJavascript("window.dispatchEvent(new Event('cbe-support-pending-action'))", null);
                } catch (Throwable ignored) {}
            }
        });
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent == null) return;
        String pendingAct = intent.getStringExtra("pendingAction");
        String callId = intent.getStringExtra("callId");
        long startedAtMs = intent.getLongExtra("startedAtMs", 0L);
        if ("answer_support_call".equals(pendingAct) && callId != null && !callId.isEmpty()) {
            SupportForegroundService.setCallUiBusy(true);
            SupportForegroundService.markCallHandledStatic(this, callId, startedAtMs);
            SupportIncomingCallActivity.finishIfOpen(callId);
            SupportStore.setPendingCallAction(this, "answer_support_call", callId);
            SupportStore.setAudioCallMode(this, true, true);
            intent.removeExtra("pendingAction");
            intent.removeExtra("callId");
            if (webView != null) {
                webView.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            String curUrl = webView.getUrl();
                            if (curUrl == null || !curUrl.contains("/support")) {
                                webView.loadUrl("https://appassets.androidplatform.net/support");
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        activeInstance = this;
        isActivityForeground = true;
        handleLaunchIntent(getIntent());
        dispatchPendingCallActionIfPresent();
        if (webView != null) {
            webView.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        webView.evaluateJavascript("window.dispatchEvent(new Event('cbe-apk-install-refresh'))", null);
                    } catch (Throwable ignored) {}
                }
            });
        }
    }

    @Override
    protected void onPause() {
        isActivityForeground = false;
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (activeInstance == this) {
            activeInstance = null;
        }
        isActivityForeground = false;
        SupportForegroundService.setCallUiBusy(false);
        SupportStore.setAudioCallMode(this, false, false);
        super.onDestroy();
    }

    public static void dispatchApkInstallEvent(final JSONObject payload) {
        final MainActivity act = activeInstance;
        if (act == null || act.webView == null || payload == null) return;
        final String jsonStr = payload.toString();
        act.webView.post(new Runnable() {
            @Override
            public void run() {
                try {
                    String js = "window.dispatchEvent(new CustomEvent('cbe-apk-install-event', { detail: " + jsonStr + " }))";
                    act.webView.evaluateJavascript(js, null);
                } catch (Throwable ignored) {}
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_WEB_MIC_PERM && pendingWebPermissionRequest != null) {
            PermissionRequest req = pendingWebPermissionRequest;
            pendingWebPermissionRequest = null;
            try {
                String[] reqResources = req.getResources() != null ? req.getResources() : new String[0];
                List<String> granted = new ArrayList<>();
                for (String res : reqResources) {
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res) &&
                        (Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)) {
                        granted.add(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
                    }
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res) &&
                        (Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)) {
                        granted.add(PermissionRequest.RESOURCE_VIDEO_CAPTURE);
                    }
                }
                if (!granted.isEmpty()) {
                    req.grant(granted.toArray(new String[0]));
                } else {
                    req.deny();
                }
            } catch (Throwable ignored) {}
        }
    }

    private void requestInitialPermissions() {
        if (Build.VERSION.SDK_INT < 23) return;
        List<String> needed = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO);
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA);
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) {
            try {
                requestPermissions(needed.toArray(new String[0]), REQ_RUNTIME_PERMS);
            } catch (Throwable ignored) {}
        }
    }

    private WebResourceResponse openLocalAssetResponse(String rawPath) {
        String decoded = rawPath;
        try {
            decoded = URLDecoder.decode(rawPath, "UTF-8");
        } catch (Throwable ignored) {}
        String cleanPath = decoded.replaceFirst("^/+", "");
        boolean isRamControlRoute = cleanPath.startsWith("ram-control");
        if (cleanPath.isEmpty() || "index.html".equals(cleanPath) || "support".equals(cleanPath) || "support/".equals(cleanPath)) {
            cleanPath = "support.html";
        } else if ("ram-control".equals(cleanPath) || "ram-control/".equals(cleanPath)) {
            cleanPath = "ram-control.html";
        }

        List<String> candidates = new ArrayList<>();
        if (cleanPath.startsWith("_next/")) {
            candidates.add("web/next_bundle/" + cleanPath.substring("_next/".length()));
        }
        candidates.add("web/" + cleanPath);
        candidates.add("web/" + cleanPath + ".html");
        candidates.add("web/" + cleanPath.replaceFirst("/+$", "") + "/index.html");

        int lastSlash = cleanPath.lastIndexOf('/');
        String fileName = lastSlash >= 0 ? cleanPath.substring(lastSlash + 1) : cleanPath;
        if (!fileName.contains(".") || "support.html".equals(cleanPath) || "ram-control.html".equals(cleanPath)) {
            if (isRamControlRoute || "ram-control.html".equals(cleanPath)) {
                candidates.add("web/ram-control.html");
                candidates.add("web/ram-control/index.html");
            } else {
                candidates.add("web/support.html");
                candidates.add("web/support/index.html");
            }
        }

        for (String candidate : candidates) {
            try {
                InputStream stream = getAssets().open(candidate);
                Map<String, String> headers = new HashMap<>();
                headers.put("Cache-Control", "no-store, no-cache, must-revalidate");
                headers.put("Access-Control-Allow-Origin", "*");
                return new WebResourceResponse(guessMimeType(candidate), "UTF-8", 200, "OK", headers, stream);
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private String guessMimeType(String path) {
        String lower = path.toLowerCase();
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "application/javascript";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".txt")) return "text/plain";
        if (lower.endsWith(".woff2")) return "font/woff2";
        return "application/octet-stream";
    }

    public class AndroidSupportBridge {
        @JavascriptInterface
        public void saveAgentSession(String apiBase, String token) {
            SupportStore.saveAgentSession(MainActivity.this, apiBase, token);
            SupportStore.startSyncService(MainActivity.this);
        }

        @JavascriptInterface
        public void clearAgentSession() {
            SupportStore.clearAgentSession(MainActivity.this);
            SupportForegroundService.stopRingingStatic(MainActivity.this);
            SupportStore.stopSyncService(MainActivity.this);
        }

        @JavascriptInterface
        public String getSavedSessionToken() {
            return SupportStore.getSavedSessionToken(MainActivity.this);
        }

        @JavascriptInterface
        public String consumePendingCallAction() {
            return SupportStore.consumePendingCallActionJson(MainActivity.this);
        }

        @JavascriptInterface
        public void stopRinger() {
            SupportForegroundService.markCurrentCallHandledStatic(MainActivity.this);
        }

        @JavascriptInterface
        public void markCallHandled(String callId) {
            SupportForegroundService.markCallHandledStatic(MainActivity.this, callId, 0L);
        }

        @JavascriptInterface
        public void setCallUiBusy(boolean busy) {
            SupportForegroundService.setCallUiBusy(busy);
        }

        @JavascriptInterface
        public void setAudioCallMode(boolean active, boolean speakerOn) {
            SupportStore.setAudioCallMode(MainActivity.this, active, speakerOn);
        }

        @JavascriptInterface
        public void requestOverlayAndBattery() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(MainActivity.this)) {
                            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(i);
                            return;
                        }
                        if (Build.VERSION.SDK_INT >= 34) {
                            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                            if (nm != null && !nm.canUseFullScreenIntent()) {
                                Intent fsi = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + getPackageName()));
                                fsi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(fsi);
                                return;
                            }
                        }
                        if (Build.VERSION.SDK_INT >= 23) {
                            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                            if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                                Intent bi = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()));
                                bi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(bi);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }

        @JavascriptInterface
        public boolean openExternalUrl(String rawUrl) {
            if (rawUrl == null || rawUrl.trim().isEmpty()) return false;
            try {
                Uri uri = Uri.parse(rawUrl.trim());
                String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase() : "";
                if (!"http".equals(scheme) && !"https".equals(scheme)) {
                    return false;
                }
                Intent viewIntent = new Intent(Intent.ACTION_VIEW, uri);
                viewIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(viewIntent);
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean canInstallUnknownApps() {
            return ApkInstallerHelper.canRequestPackageInstalls(MainActivity.this);
        }

        @JavascriptInterface
        public void openInstallUnknownAppsSettings() {
            ApkInstallerHelper.openInstallUnknownAppsSettings(MainActivity.this);
        }

        @JavascriptInterface
        public String getInstalledAppsJson() {
            return ApkInstallerHelper.getInstalledAppsJson(MainActivity.this);
        }

        @JavascriptInterface
        public String getDownloadedApksJson() {
            return ApkInstallerHelper.getDownloadedApksJson(MainActivity.this);
        }

        @JavascriptInterface
        public String getApkInstallStateJson() {
            return ApkInstallerHelper.getAllInstallStatesJson();
        }

        @JavascriptInterface
        public boolean downloadApkToCache(String appKey, String apkUrl) {
            return ApkInstallerHelper.startDownloadOnly(MainActivity.this, appKey, apkUrl);
        }

        @JavascriptInterface
        public boolean installCachedApk(String appKey) {
            return ApkInstallerHelper.installDownloadedApk(MainActivity.this, appKey);
        }

        @JavascriptInterface
        public boolean installApkFromUrl(String appKey, String apkUrl) {
            return ApkInstallerHelper.startDownloadAndInstall(MainActivity.this, appKey, apkUrl);
        }

        @JavascriptInterface
        public boolean openInstalledApp(String appKey) {
            return ApkInstallerHelper.openInstalledApp(MainActivity.this, appKey);
        }

        @JavascriptInterface
        public String getSelfAppInfoJson() {
            return ApkInstallerHelper.getSelfAppInfoJson(MainActivity.this, "support");
        }

        @JavascriptInterface
        public boolean installSelfApkUpdate(String primaryUrl, String fallbackUrl) {
            return ApkInstallerHelper.startDownloadAndInstallWithFallback(
                MainActivity.this,
                "support",
                primaryUrl,
                fallbackUrl
            );
        }

        @JavascriptInterface
        public void switchAppMode(final String mode) {
            if (webView == null) return;
            final String targetUrl = "ram-control".equalsIgnoreCase(mode) || "control".equalsIgnoreCase(mode)
                ? "https://appassets.androidplatform.net/ram-control"
                : "https://appassets.androidplatform.net/support";
            webView.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        webView.loadUrl(targetUrl);
                    } catch (Throwable ignored) {}
                }
            });
        }
    }
}
