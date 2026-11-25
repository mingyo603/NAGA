package com.example.naga.ui.auth;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewClientCompat;

public class AddressSearchActivity extends Activity {

    private static final String ASSET_HOST =
            "appassets.androidplatform.net";

    private static final String ADDRESS_URL =
            "https://" + ASSET_HOST + "/assets/address_search.html";

    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        setContentView(webView);

        WebViewAssetLoader assetLoader =
                new WebViewAssetLoader.Builder()
                        .addPathHandler(
                                "/assets/",
                                new WebViewAssetLoader.AssetsPathHandler(this)
                        )
                        .build();

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);

        webView.addJavascriptInterface(
                new AddressBridge(),
                "Android"
        );

        webView.setWebViewClient(new WebViewClientCompat() {

            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view,
                    WebResourceRequest request
            ) {
                return assetLoader.shouldInterceptRequest(
                        request.getUrl()
                );
            }

            @Override
            public boolean shouldOverrideUrlLoading(
                    @NonNull WebView view,
                    @NonNull WebResourceRequest request
            ) {
                return request.isForMainFrame()
                        && !ASSET_HOST.equals(
                        request.getUrl().getHost()
                );
            }
        });

        webView.loadUrl(ADDRESS_URL);
    }

    public class AddressBridge {

        @JavascriptInterface
        public void onAddressSelected(
                String zipcode,
                String address
        ) {
            runOnUiThread(() -> {

                if (address == null || address.trim().isEmpty()) {
                    return;
                }

                Intent intent = new Intent();

                intent.putExtra("zipcode", zipcode);
                intent.putExtra("address", address);

                setResult(Activity.RESULT_OK, intent);
                finish();
            });
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
        }

        super.onDestroy();
    }
}
