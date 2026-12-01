package com.example.naga;

import androidx.test.core.app.ApplicationProvider;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.functions.FirebaseFunctions;
import org.json.JSONObject;
import org.json.JSONArray;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Local demo project only. Admin REST is reserved for fixture setup and teardown. */
final class KindergartenTestEmulator {
    private static final String PROJECT = "demo-naga";
    private static final String HOST = "10.0.2.2";
    private static final String DOCS = "http://" + HOST + ":8080/v1/projects/" + PROJECT + "/databases/(default)/documents";
    FirebaseApp app;
    FirebaseAuth auth;
    FirebaseFirestore db;
    FirebaseFunctions functions;

    void open() {
        String id = UUID.randomUUID().toString().replace("-", "");
        FirebaseOptions options = new FirebaseOptions.Builder()
                .setProjectId(PROJECT)
                .setApplicationId("1:1234567890:android:1234567890abcdef")
                // Unique fake key isolates Auth emulator state across test FirebaseApp lifecycles.
                .setApiKey("AIza" + id + "000").build();
        app = FirebaseApp.initializeApp(ApplicationProvider.getApplicationContext(), options, "kg-test-" + id);
        auth = FirebaseAuth.getInstance(app);
        auth.useEmulator(HOST, 9099);
        db = FirebaseFirestore.getInstance(app);
        db.setFirestoreSettings(new FirebaseFirestoreSettings.Builder().setPersistenceEnabled(false).build());
        db.useEmulator(HOST, 8080);
        functions = FirebaseFunctions.getInstance(app, "asia-northeast3");
        functions.useEmulator(HOST, 5001);
    }

    void close() throws Exception {
        try {
            if (auth != null) auth.signOut();
            if (db != null) Tasks.await(db.terminate(), 30, TimeUnit.SECONDS);
        } finally {
            if (app != null) app.delete();
        }
    }

    static void seed(String path, Map<String, Object> data) throws Exception {
        JSONObject fields = new JSONObject();
        for (Map.Entry<String, Object> e : data.entrySet()) {
            JSONObject value = encodeValue(e.getValue());
            fields.put(e.getKey(), value);
        }
        JSONObject doc = new JSONObject().put("name", "projects/" + PROJECT + "/databases/(default)/documents/" + path).put("fields", fields);
        request("POST", DOCS + ":commit", new JSONObject().put("writes", new JSONArray().put(new JSONObject().put("update", doc))));
    }

    static String randomInviteCode() {
        java.security.SecureRandom random = new java.security.SecureRandom();
        String letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
        String digits = "0123456789";
        String all = letters + digits;
        java.util.List<Character> chars = new java.util.ArrayList<>();
        chars.add(letters.charAt(random.nextInt(letters.length())));
        chars.add(digits.charAt(random.nextInt(digits.length())));
        while (chars.size() < 6) chars.add(all.charAt(random.nextInt(all.length())));
        java.util.Collections.shuffle(chars, random);
        StringBuilder code = new StringBuilder();
        for (char c : chars) code.append(c);
        return code.toString();
    }

    private static JSONObject encodeValue(Object v) throws Exception {
        JSONObject value = new JSONObject();
        if (v == null) value.put("nullValue", JSONObject.NULL);
        else if (v instanceof Boolean) value.put("booleanValue", v);
        else if (v instanceof String) value.put("stringValue", v);
        else if (v instanceof com.google.firebase.firestore.GeoPoint) {
            com.google.firebase.firestore.GeoPoint geo = (com.google.firebase.firestore.GeoPoint) v;
            value.put("geoPointValue", new JSONObject().put("latitude", geo.getLatitude()).put("longitude", geo.getLongitude()));
        } else if (v instanceof Map) {
            JSONObject fields = new JSONObject();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) v).entrySet()) {
                if (!(entry.getKey() instanceof String)) throw new IllegalArgumentException("Fixture map key must be a string");
                fields.put((String) entry.getKey(), encodeValue(entry.getValue()));
            }
            value.put("mapValue", new JSONObject().put("fields", fields));
        } else if (v instanceof Timestamp) {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            value.put("timestampValue", format.format(((Timestamp) v).toDate()));
        } else throw new IllegalArgumentException("Unsupported fixture value " + v.getClass());
        return value;
    }

    // Local emulator only; distinguish an absent document from a failed request.
    static boolean documentExists(String path) throws Exception {
        return request("GET", DOCS + "/" + path, null) != null;
    }

    static void delete(String path) throws Exception {
        request("DELETE", DOCS + "/" + path, null);
    }

    static void deleteNotifications(String uid) throws Exception {
        String path = "users/" + uid + "/notifications";
        String next = "";
        java.util.List<String> paths = new java.util.ArrayList<>();
        do {
            JSONObject page = request("GET", DOCS + "/" + path + "?pageSize=100" + (next.isEmpty() ? "" : "&pageToken=" + java.net.URLEncoder.encode(next, "UTF-8")), null);
            JSONArray documents = page.optJSONArray("documents");
            if (documents != null) for (int i = 0; i < documents.length(); i++) {
                String name = documents.getJSONObject(i).getString("name");
                String prefix = "projects/" + PROJECT + "/databases/(default)/documents/" + path + "/";
                if (!name.startsWith(prefix)) throw new IOException("Unexpected notification path");
                paths.add(path + "/" + name.substring(prefix.length()));
            }
            next = page.optString("nextPageToken", "");
        } while (!next.isEmpty());
        for (String document : paths) delete(document);
    }

    private static JSONObject request(String method, String url, JSONObject body) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Authorization", "Bearer owner");
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                try (java.io.OutputStream out = connection.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            if (status == 404 && method.equals("DELETE")) return new JSONObject();
            if (status == 404 && method.equals("GET") && !url.contains("?")) return null;
            if (status < 200 || status >= 300) throw new IOException("Local fixture " + method + " failed: " + status);
            try (InputStream in = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096]; int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
                return text.isEmpty() ? new JSONObject() : new JSONObject(text);
            }
        } finally { connection.disconnect(); }
    }
}
