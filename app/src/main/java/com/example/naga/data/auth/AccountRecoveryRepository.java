package com.example.naga.data.auth;

import android.app.Activity;
import android.content.Context;
import android.util.Log;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthOptions;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.firebase.auth.UserInfo;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.MemoryCacheSettings;
import com.google.firebase.firestore.Source;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Phone verification for account recovery, isolated from the main login session.
 *  Create one instance per screen; invoke public methods on the main thread.
 *  FindIdActivity must call close() in onDestroy(), including when verification is running. */
public final class AccountRecoveryRepository implements AutoCloseable {
    private final FirebaseApp app;
    private final FirebaseAuth auth;
    private final FirebaseFirestore db;
    private boolean busy;
    private boolean closed;
    private String requestedPhone;

    public AccountRecoveryRepository(Context context) {
        this(context, FirebaseApp.getInstance().getOptions(), null);
    }

    // Package-private constructor for isolated local emulator tests.
    AccountRecoveryRepository(Context context, FirebaseOptions options, String emulatorHost) {
        if (emulatorHost != null && (!"10.0.2.2".equals(emulatorHost)
                || !"demo-naga".equals(options.getProjectId()))) {
            throw new IllegalArgumentException("Only the local demo emulator is supported");
        }
        app = FirebaseApp.initializeApp(context.getApplicationContext(),
                options,
                "account-recovery-" + UUID.randomUUID());
        auth = FirebaseAuth.getInstance(app);
        db = FirebaseFirestore.getInstance(app);
        db.setFirestoreSettings(new FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build());
        if (emulatorHost != null) {
            auth.useEmulator(emulatorHost, 9099);
            db.useEmulator(emulatorHost, 8080);
        }
    }

    public void sendPhoneVerificationCode(Activity activity, String phoneNumber,
            PhoneAuthProvider.OnVerificationStateChangedCallbacks callbacks) {
        if (closed || busy) {
            throw new IllegalStateException("현재 인증 요청을 처리할 수 없습니다.");
        }
        if (activity == null || callbacks == null) {
            throw new IllegalArgumentException("휴대폰 인증 정보가 없습니다.");
        }
        preparePhoneVerification(phoneNumber);
        PhoneAuthOptions options = PhoneAuthOptions.newBuilder(auth)
                .setPhoneNumber(requestedPhone)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setActivity(activity)
                .setCallbacks(callbacks)
                .build();
        PhoneAuthProvider.verifyPhoneNumber(options);
    }

    // Shared preparation step; emulator tests obtain the SMS session via local REST.
    void preparePhoneVerification(String phoneNumber) {
        if (closed || busy) throw new IllegalStateException("Recovery unavailable");
        requestedPhone = AuthRepository.toFirebasePhoneNumber(phoneNumber);
    }

    public Task<String> findLoginId(String verificationId, String code) {
        if (verificationId == null || verificationId.trim().isEmpty()
                || code == null || !code.matches("[0-9]{6}")) {
            return Tasks.forException(new IllegalArgumentException(
                    "6자리 인증번호를 입력해주세요."));
        }
        try {
            return findLoginId(PhoneAuthProvider.getCredential(verificationId, code));
        } catch (IllegalArgumentException e) {
            return Tasks.forException(e);
        }
    }

    // Also handles Firebase's automatic SMS verification callback.
    public Task<String> findLoginId(PhoneAuthCredential credential) {
        if (closed || busy || requestedPhone == null || credential == null) {
            return Tasks.forException(new IllegalStateException("휴대폰 인증을 먼저 요청해주세요."));
        }
        final String expectedPhone = requestedPhone;
        busy = true;
        return auth.signInWithCredential(credential)
                .onSuccessTask(result -> resolveAccount(result, expectedPhone))
                .continueWithTask(task -> {
                    try {
                        auth.signOut();
                    } finally {
                        busy = false;
                        if (closed) app.delete();
                    }
                    return task;
                });
    }

    private Task<String> resolveAccount(AuthResult result, String expectedPhone) {
        FirebaseUser user = result.getUser();
        if (user == null) return noAccount();

        // Phone sign-in can create a phone-only Auth account for an unknown number.
        // Only remove the account explicitly identified as newly created by this sign-in.
        if (result.getAdditionalUserInfo() != null
                && result.getAdditionalUserInfo().isNewUser()) {
            return user.delete().continueWithTask(task -> {
                if (!task.isSuccessful()) {
                    Log.w("AccountRecovery", "New recovery account cleanup failed");
                }
                return noAccount();
            });
        }

        if (!AuthRepository.isSamePhoneNumber(expectedPhone, user.getPhoneNumber())) {
            return noAccount();
        }
        String email = user.getEmail();
        boolean hasPasswordProvider = false;
        for (UserInfo provider : user.getProviderData()) {
            if (EmailAuthProvider.PROVIDER_ID.equals(provider.getProviderId())) {
                hasPasswordProvider = true;
                break;
            }
        }
        if (!hasPasswordProvider || email == null || email.trim().isEmpty()) {
            return noAccount();
        }
        // Confirm a completed NAGA registration. This is a single authenticated
        // owner read, not a query over private telephone numbers or email addresses.
        return db.collection("users").document(user.getUid()).get(Source.SERVER)
                .onSuccessTask(snapshot -> snapshot.exists()
                        ? Tasks.forResult(email) : noAccount());
    }

    private static Task<String> noAccount() {
        return Tasks.forException(new NoAccountException());
    }

    public static final class NoAccountException extends IllegalStateException {
        public NoAccountException() {
            super("해당 휴대폰 번호로 가입된 아이디가 없습니다.");
        }
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        requestedPhone = null;
        if (!busy) {
            auth.signOut();
            app.delete();
        }
    }
}
