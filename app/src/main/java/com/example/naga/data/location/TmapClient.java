package com.example.naga.data.location;

import com.example.naga.data.common.model.TravelMode;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.GeoPoint;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Tmap 경로 API (SK open API) 호출.
 * - 도보: POST /tmap/routes/pedestrian?version=1
 * - 자동차: POST /tmap/routes?version=1
 * 네트워크는 백그라운드 스레드에서 호출하고, 결과는 Task로 돌려준다.
 *
 * 앱 키는 코드에 직접 쓰지 말고 local.properties → BuildConfig.TMAP_APP_KEY 로 넘긴다.
 *   new TmapClient(BuildConfig.TMAP_APP_KEY)
 */
public class TmapClient implements RouteFinder {

    private static final String PEDESTRIAN_URL = "https://apis.openapi.sk.com/tmap/routes/pedestrian?version=1";
    private static final String CAR_URL = "https://apis.openapi.sk.com/tmap/routes?version=1";
    private static final int TIMEOUT_MS = 10_000;
    private static final Executor EXECUTOR = Executors.newFixedThreadPool(2);

    private final String appKey;

    public TmapClient(String appKey) {
        this.appKey = appKey;
    }

    @Override
    public Task<Route> findRoute(GeoPoint from, GeoPoint to, TravelMode mode) {
        if (from == null || to == null || mode == null) {
            return Tasks.forException(new IllegalArgumentException("출발지, 도착지, 이동 수단이 필요해요"));
        }
        if (appKey == null || appKey.trim().isEmpty()) {
            return Tasks.forException(new IllegalStateException(
                    "Tmap 앱 키가 없어요. local.properties의 TMAP_APP_KEY를 확인해 주세요"));
        }
        String url = mode == TravelMode.WALK ? PEDESTRIAN_URL : CAR_URL;
        return Tasks.call(EXECUTOR, () -> parse(post(url, requestBody(from, to, mode))));
    }

    /** 요청 본문. Tmap 좌표는 X = 경도, Y = 위도 순서 */
    static String requestBody(GeoPoint from, GeoPoint to, TravelMode mode) throws JSONException {
        JSONObject body = new JSONObject();
        body.put("startX", from.getLongitude());
        body.put("startY", from.getLatitude());
        body.put("endX", to.getLongitude());
        body.put("endY", to.getLatitude());
        body.put("reqCoordType", "WGS84GEO");
        body.put("resCoordType", "WGS84GEO");
        if (mode == TravelMode.WALK) {
            // 보행자 API는 출발지·도착지 이름이 필수 (화면에 쓰지 않으니 고정값)
            body.put("startName", "start");
            body.put("endName", "end");
        }
        return body.toString();
    }

    private String post(String url, String body) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("appKey", appKey);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Accept", "application/json");
            try (OutputStream out = conn.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("Tmap 경로 조회 실패 (HTTP " + code + "): " + readAll(conn.getErrorStream()));
            }
            return readAll(conn.getInputStream());
        } finally {
            conn.disconnect();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream is = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n;
            while ((n = is.read(chunk)) != -1) {
                buf.write(chunk, 0, n);
            }
            return new String(buf.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Tmap 응답(GeoJSON FeatureCollection)을 Route로 바꾼다.
     * totalTime(초), totalDistance(m)는 첫 번째 feature의 properties에만 들어 있다.
     * 경로 좌표는 LineString feature들의 coordinates([경도, 위도])를 이어 붙인다.
     */
    public static Route parse(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        JSONArray features = root.optJSONArray("features");
        if (features == null || features.length() == 0) {
            throw new JSONException("Tmap 응답에 경로가 없어요");
        }
        JSONObject first = features.getJSONObject(0).getJSONObject("properties");
        int totalTime = first.getInt("totalTime");
        int totalDistance = first.getInt("totalDistance");

        List<GeoPoint> path = new ArrayList<>();
        for (int i = 0; i < features.length(); i++) {
            JSONObject geometry = features.getJSONObject(i).optJSONObject("geometry");
            if (geometry == null || !"LineString".equals(geometry.optString("type"))) continue;
            JSONArray coords = geometry.getJSONArray("coordinates");
            for (int j = 0; j < coords.length(); j++) {
                JSONArray c = coords.getJSONArray(j);
                GeoPoint p = new GeoPoint(c.getDouble(1), c.getDouble(0));
                if (path.isEmpty() || !path.get(path.size() - 1).equals(p)) {
                    path.add(p);
                }
            }
        }
        return new Route(totalTime, totalDistance, path);
    }
}
