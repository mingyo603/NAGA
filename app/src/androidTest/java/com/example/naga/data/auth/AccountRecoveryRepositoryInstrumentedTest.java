package com.example.naga.data.auth;

import static org.junit.Assert.*;
import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.security.SecureRandom;

@RunWith(AndroidJUnit4.class)
public class AccountRecoveryRepositoryInstrumentedTest {
    private static final String HOST = "10.0.2.2";
    private static final String PROJECT = "demo-naga";
    private static final String KEY = "AIzaSy" + "123456789012345678901234567890123";
    private static final String AUTH = "http://" + HOST + ":9099";
    private static final String DOCS = "http://" + HOST + ":8080/v1/projects/" + PROJECT + "/databases/(default)/documents/";
    private static final String PASSWORD = "TestPassword123!";

    private static <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }
    private static JSONObject request(String method, String url, JSONObject body, boolean admin) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10000); c.setReadTimeout(10000);
            c.setRequestMethod(method);
            if (admin) c.setRequestProperty("Authorization", "Bearer owner");
            if (body != null) {
                c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = c.getOutputStream()) { out.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            }
            int status = c.getResponseCode();
            if (status < 200 || status >= 300) throw new IllegalStateException("Local emulator HTTP " + status + " for " + method);
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] bytes = new byte[4096]; int n;
                while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n);
                String raw = new String(out.toByteArray(), StandardCharsets.UTF_8);
                return raw.trim().isEmpty() ? new JSONObject() : new JSONObject(raw);
            }
        } finally { c.disconnect(); }
    }
    private static JSONArray lookupPhone(String phone) throws Exception {
        JSONObject result = request("POST", AUTH + "/identitytoolkit.googleapis.com/v1/projects/"
                + PROJECT + "/accounts:lookup", new JSONObject().put("phoneNumber",
                new JSONArray().put(phone)), true);
        JSONArray users = result.optJSONArray("users");
        return users == null ? new JSONArray() : users;
    }
    private static String[] sms(String phone) throws Exception {
        String session = request("POST", AUTH + "/identitytoolkit.googleapis.com/v1/accounts:sendVerificationCode?key=" + KEY,
                new JSONObject().put("phoneNumber", phone), false).getString("sessionInfo");
        JSONArray codes = request("GET", AUTH + "/emulator/v1/projects/" + PROJECT + "/verificationCodes", null, false).getJSONArray("verificationCodes");
        for (int i = 0; i < codes.length(); i++) {
            JSONObject item = codes.getJSONObject(i);
            if (session.equals(item.optString("sessionInfo"))) return new String[]{session, item.getString("code")};
        }
        throw new AssertionError("SMS session not found in local emulator");
    }
    private static Task<String> recover(AccountRecoveryRepository repo, String phone, String[] sms) {
        AtomicReference<Task<String>> result = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            repo.preparePhoneVerification(phone);
            result.set(repo.findLoginId(sms[0], sms[1]));
        });
        return result.get();
    }
    private static void expectFailure(Task<String> task, Class<?> type) throws Exception {
        try { await(task); fail("Expected " + type.getSimpleName()); }
        catch (ExecutionException e) { assertTrue(String.valueOf(e.getCause()), type.isInstance(e.getCause())); }
    }
    private static String phone() { return String.format(Locale.US, "+8210%08d", new SecureRandom().nextInt(100000000)); }

    @Test(timeout = 180000)
    public void recoveryReturnsOnlyVerifiedRegisteredAccount() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String id = UUID.randomUUID().toString();
        FirebaseOptions options = new FirebaseOptions.Builder().setProjectId(PROJECT)
                .setApplicationId("1:1234567890:android:1234567890abcdef").setApiKey(KEY).build();
        FirebaseApp fixture = FirebaseApp.initializeApp(context, options, "recovery-fixture-" + id);
        FirebaseAuth auth = FirebaseAuth.getInstance(fixture);
        auth.useEmulator(HOST, 9099);
        AccountRecoveryRepository repo = new AccountRecoveryRepository(context, options, HOST);
        String email = "recovery-" + id + "@example.com";
        String number = phone(); String unknown = phone();
        String uid = null;
        try {
            FirebaseUser user = await(auth.createUserWithEmailAndPassword(email, PASSWORD)).getUser();
            assertNotNull(user); uid = user.getUid();
            String[] enrollment = sms(number);
            await(user.linkWithCredential(PhoneAuthProvider.getCredential(enrollment[0], enrollment[1])));
            JSONObject doc = new JSONObject().put("name", "projects/" + PROJECT + "/databases/(default)/documents/users/" + uid)
                    .put("fields", new JSONObject().put("role", new JSONObject().put("stringValue", "PARENT")));
            JSONObject writes = new JSONObject().put("writes", new JSONArray().put(new JSONObject().put("update", doc)));
            request("POST", DOCS.substring(0, DOCS.length() - 1) + ":commit", writes, true);
            assertEquals(email, await(recover(repo, number, sms(number))));
            assertEquals(uid, auth.getCurrentUser().getUid());
            String[] wrong = sms(number);
            wrong[1] = "000000".equals(wrong[1]) ? "111111" : "000000";
            expectFailure(recover(repo, number, wrong), FirebaseAuthInvalidCredentialsException.class);
            // Positive control: the admin lookup must find the registered phone.
            assertEquals(uid, lookupPhone(number).getJSONObject(0).getString("localId"));
            assertEquals(0, lookupPhone(unknown).length());
            expectFailure(recover(repo, unknown, sms(unknown)), AccountRecoveryRepository.NoAccountException.class);
            assertEquals("Temporary Auth account must be deleted", 0, lookupPhone(unknown).length());
            assertEquals(uid, auth.getCurrentUser().getUid());
            // A fresh successful recovery also checks the repository can be reused after failures.
            assertEquals(email, await(recover(repo, number, sms(number))));
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(repo::close);
            try {
                if (uid != null) request("DELETE", DOCS + "users/" + uid, null, true);
            } finally {
                try { if (auth.getCurrentUser() != null) await(auth.getCurrentUser().delete()); }
                finally { auth.signOut(); fixture.delete(); }
            }
        }
    }
}
