package com.example.naga.ui.auth;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewClientCompat;

import com.example.naga.BuildConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AddressSearchActivity extends Activity {

    private static final String ASSET_HOST =
            "appassets.androidplatform.net";

    private static final String ADDRESS_URL =
            "https://" + ASSET_HOST + "/assets/address_search.html";

    private WebView webView;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    private boolean isSearching = false;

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

        webView.setWebChromeClient(new WebChromeClient());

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

    // 카카오 주소 검색 결과 수신
    public class AddressBridge {

        @JavascriptInterface
        public void onAddressSelected(
                String zipcode,
                String address
        ) {
            runOnUiThread(() -> {

                if (isFinishing() || isDestroyed()) {
                    return;
                }

                if (address == null || address.trim().isEmpty()) {
                    Toast.makeText(
                            AddressSearchActivity.this,
                            "주소를 확인할 수 없습니다.",
                            Toast.LENGTH_SHORT
                    ).show();
                    return;
                }

                if (isSearching) {
                    return;
                }

                isSearching = true;

                String roadAddress = address.trim();

                Toast.makeText(
                        AddressSearchActivity.this,
                        "주소 위치를 확인하고 있습니다.",
                        Toast.LENGTH_SHORT
                ).show();

                searchAddressCoordinate(zipcode, roadAddress);
            });
        }
    }

    // 카카오 REST API로 주소 좌표 조회
    public void searchAddressCoordinate(
            String zipcode,
            String address
    ) {

        executor.execute(() -> {

            HttpURLConnection connection = null;

            try {

                String restKey = BuildConfig.KAKAO_REST_KEY;

                if (restKey == null || restKey.trim().isEmpty()) {
                    throw new IllegalStateException(
                            "카카오 REST API 키가 설정되지 않았습니다."
                    );
                }

                String encodedAddress = URLEncoder.encode(
                        address,
                        StandardCharsets.UTF_8.name()
                );

                String apiUrl =
                        "https://dapi.kakao.com/v2/local/search/address.json"
                                + "?query=" + encodedAddress;

                URL url = new URL(apiUrl);

                connection = (HttpURLConnection) url.openConnection();

                connection.setRequestMethod("GET");
                connection.setRequestProperty(
                        "Authorization",
                        "KakaoAK " + restKey.trim()
                );

                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);

                int responseCode = connection.getResponseCode();

                InputStream inputStream;

                if (responseCode >= 200 && responseCode < 300) {
                    inputStream = connection.getInputStream();
                } else {
                    inputStream = connection.getErrorStream();
                }

                if (inputStream == null) {
                    throw new IllegalStateException(
                            "카카오 주소 조회 응답이 없습니다."
                    );
                }

                StringBuilder response = new StringBuilder();

                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(
                                inputStream,
                                StandardCharsets.UTF_8
                        )
                )) {

                    String line;

                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                }

                if (responseCode < 200 || responseCode >= 300) {
                    throw new IllegalStateException(
                            "주소 좌표 조회에 실패했습니다. HTTP "
                                    + responseCode
                    );
                }

                JSONObject jsonObject =
                        new JSONObject(response.toString());

                JSONArray documents =
                        jsonObject.getJSONArray("documents");

                if (documents.length() == 0) {
                    throw new IllegalStateException(
                            "해당 주소의 좌표를 찾을 수 없습니다."
                    );
                }

                JSONObject result = documents.getJSONObject(0);

                // 카카오 API: x = 경도, y = 위도
                double longitude =
                        Double.parseDouble(result.getString("x"));

                double latitude =
                        Double.parseDouble(result.getString("y"));

                if (latitude < -90 || latitude > 90
                        || longitude < -180 || longitude > 180) {
                    throw new IllegalStateException(
                            "올바르지 않은 주소 좌표입니다."
                    );
                }

                runOnUiThread(() -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    Intent intent = new Intent();

                    intent.putExtra("zipcode", zipcode);
                    intent.putExtra("address", address);
                    intent.putExtra("latitude", latitude);
                    intent.putExtra("longitude", longitude);

                    setResult(Activity.RESULT_OK, intent);
                    finish();
                });

            } catch (Exception e) {

                runOnUiThread(() -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    isSearching = false;

                    Toast.makeText(
                            AddressSearchActivity.this,
                            e.getMessage() == null
                                    ? "주소 위치 조회에 실패했습니다."
                                    : e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });

            } finally {

                if (connection != null) {
                    connection.disconnect();
                }
            }
        });
    }

    @Override
    protected void onDestroy() {

        if (webView != null) {
            webView.destroy();
            webView = null;
        }

        executor.shutdownNow();

        super.onDestroy();
    }
}