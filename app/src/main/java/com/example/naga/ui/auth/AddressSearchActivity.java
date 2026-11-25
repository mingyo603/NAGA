package com.example.naga.ui.auth;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class AddressSearchActivity extends Activity {

    private WebView webView;

    private final String ADDRESS_URL =
            "https://yo00onseo.github.io/naga-address/";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);

        webView.addJavascriptInterface(
                new AddressBridge(),
                "Android"
        );

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(
                    WebView view,
                    String url
            ) {
                return !url.startsWith(ADDRESS_URL);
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
                Intent intent = new Intent();

                intent.putExtra("zipcode", zipcode);
                intent.putExtra("address", address);

                setResult(RESULT_OK, intent);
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
