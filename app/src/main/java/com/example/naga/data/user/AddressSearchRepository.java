package com.example.naga.data.user;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.GeoPoint;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AddressSearchRepository {

    private static final String BASE_URL =
            "https://apis.openapi.sk.com/tmap/geo/fullAddrGeo";
    private static final int TIMEOUT_MS = 10000;
    private static final int MAX_RESULTS = 20;
    private static final int MAX_ERROR_LENGTH = 500;
    private static final ExecutorService EXECUTOR =
            Executors.newFixedThreadPool(2);

    private final String appKey;
    private final String baseUrl;

    public AddressSearchRepository(String appKey) {
        this(appKey, BASE_URL);
    }

    // 테스트에서 로컬 HTTP 서버로 오류 응답 경로를 검증하기 위한 생성자.
    public AddressSearchRepository(String appKey, String baseUrl) {
        this.appKey = appKey;
        this.baseUrl = baseUrl;
    }

    public static class AddressResult {
        public final String roadAddress;
        public final GeoPoint geo;

        public AddressResult(String roadAddress, GeoPoint geo) {
            this.roadAddress = roadAddress;
            this.geo = geo;
        }
    }

    // 도로명 주소 검색 및 좌표 변환
    public Task<List<AddressResult>> searchAddresses(String keyword) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return Tasks.forException(
                    new IllegalArgumentException("검색할 주소를 입력해주세요."));
        }
        if (appKey == null || appKey.trim().isEmpty()) {
            return Tasks.forException(
                    new IllegalStateException("Tmap API 키가 필요합니다."));
        }
        String searchText = keyword.trim();
        return Tasks.call(EXECUTOR, () -> {
            String requestUrl = buildUrl(searchText);
            String response = request(requestUrl);
            return parse(response);
        });
    }

    private String buildUrl(String keyword) throws Exception {
        return baseUrl
                + "?version=1"
                + "&addressFlag=F02"
                + "&coordType=WGS84GEO"
                + "&format=json"
                + "&page=1"
                + "&count=" + MAX_RESULTS
                + "&fullAddr=" + URLEncoder.encode(
                keyword, StandardCharsets.UTF_8.name());
    }

    private String request(String requestUrl) throws IOException {
        HttpURLConnection connection =
                (HttpURLConnection) new URL(requestUrl).openConnection();
        try {
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("appKey", appKey);
            connection.setRequestProperty("Accept", "application/json");

            int responseCode = connection.getResponseCode();
            if (responseCode < 200 || responseCode >= 300) {
                String errorBody = "";
                try {
                    InputStream errorStream = connection.getErrorStream();
                    if (errorStream != null) {
                        errorBody = readAll(errorStream);
                    }
                } catch (IOException ignored) {
                    // 오류 본문을 읽지 못해도 HTTP 상태 코드는 전달한다.
                }
                throw new IOException(formatHttpError(responseCode, errorBody));
            }
            return readAll(connection.getInputStream());
        } finally {
            connection.disconnect();
        }
    }

    private String formatHttpError(int responseCode, String errorBody) {
        String message = "주소 검색 API 요청 실패: HTTP " + responseCode;
        if (errorBody == null || errorBody.trim().isEmpty()) {
            return message;
        }
        // 상세 오류는 길이를 제한하고 제어문자를 제거한다.
        // 키가 서버 응답에 포함될 경우 그대로 노출하지 않는다.
        String safeBody = errorBody.replaceAll("[\\p{Cntrl}]", " ").trim();
        if (appKey != null && !appKey.isEmpty()) {
            safeBody = safeBody.replace(appKey, "[REDACTED]");
        }
        if (safeBody.length() > MAX_ERROR_LENGTH) {
            safeBody = safeBody.substring(0, MAX_ERROR_LENGTH) + "...";
        }
        return safeBody.isEmpty() ? message : message + " / Tmap 오류: " + safeBody;
    }

    private static String readAll(InputStream input) throws IOException {
        try (InputStream stream = input;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = stream.read(buffer)) != -1) {
                output.write(buffer, 0, length);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    // Tmap 응답을 주소와 GeoPoint 목록으로 변환
    public static List<AddressResult> parse(String json) throws JSONException {
        List<AddressResult> results = new ArrayList<>();
        JSONObject root = new JSONObject(json);
        JSONObject coordinateInfo = root.optJSONObject("coordinateInfo");
        if (coordinateInfo == null) {
            throw new JSONException("주소 검색 응답 형식이 올바르지 않습니다.");
        }
        JSONArray coordinates = coordinateInfo.optJSONArray("coordinate");
        if (coordinates == null) {
            return results;
        }
        for (int i = 0; i < coordinates.length(); i++) {
            JSONObject item = coordinates.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String city = item.optString("city_do", "").trim();
            String district = item.optString("gu_gun", "").trim();
            String town = item.optString("eup_myun", "").trim();
            String road = item.optString("newRoadName", "").trim();
            String number = item.optString("newBuildingIndex", "").trim();
            if (road.isEmpty() || number.isEmpty()) {
                continue;
            }
            String latText = item.optString("newLat", "").trim();
            String lonText = item.optString("newLon", "").trim();
            // 입구 좌표가 제공되면 하원 경로 계산에 우선 사용
            String entranceLat = item.optString("newLatEntr", "").trim();
            String entranceLon = item.optString("newLonEntr", "").trim();
            if (!entranceLat.isEmpty() && !entranceLon.isEmpty()) {
                latText = entranceLat;
                lonText = entranceLon;
            }
            try {
                double latitude = Double.parseDouble(latText);
                double longitude = Double.parseDouble(lonText);
                if (!Double.isFinite(latitude) || !Double.isFinite(longitude)
                        || latitude < -90 || latitude > 90
                        || longitude < -180 || longitude > 180) {
                    continue;
                }
                StringBuilder address = new StringBuilder();
                append(address, city);
                append(address, district);
                append(address, town);
                append(address, road);
                append(address, number);
                results.add(new AddressResult(
                        address.toString(), new GeoPoint(latitude, longitude)));
            } catch (NumberFormatException ignored) {
                // 좌표가 없는 검색 결과는 건너뜀
            }
        }
        return results;
    }

    private static void append(StringBuilder builder, String value) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        if (builder.length() > 0) {
            builder.append(" ");
        }
        builder.append(value.trim());
    }
}