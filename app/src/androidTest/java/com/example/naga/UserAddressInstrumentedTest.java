package com.example.naga;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.UserPrivate;
import com.example.naga.data.user.UserRepository;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.GeoPoint;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class UserAddressInstrumentedTest {

    private static final String TAG = "NAGA_ADDRESS_TEST";
    private static final String PASSWORD = "Test123456!";

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final UserRepository repository = new UserRepository();

    // Firebase 비동기 작업 완료 대기
    private <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }

    // 저장된 개인정보 읽기
    private UserPrivate readPrivate(String uid) throws Exception {

        DocumentSnapshot snapshot = await(
                FirestorePaths.privateInfo(db, uid).get()
        );

        assertTrue(snapshot.exists());

        UserPrivate result = snapshot.toObject(UserPrivate.class);
        assertNotNull(result);

        return result;
    }

    // 회원 기본정보의 home_geo 확인
    private void assertHomeGeo(
            DocumentReference userRef,
            GeoPoint expected) throws Exception {

        DocumentSnapshot snapshot = await(userRef.get());

        assertTrue(snapshot.exists());
        assertEquals(expected, snapshot.getGeoPoint("home_geo"));
    }

    // 실패해야 하는 작업 확인
    private void assertTaskFails(Task<?> task) throws Exception {

        try {
            await(task);
            fail("실패해야 하는 작업이 성공했습니다.");
        } catch (ExecutionException expected) {
            assertNotNull(expected.getCause());
        }
    }

    // 주소 목록 조회 및 확인
    private Map<String, UserPrivate.Address> getAddresses(
            String uid) throws Exception {

        UserPrivate userPrivate = readPrivate(uid);

        assertNotNull(userPrivate.addresses);
        return userPrivate.addresses;
    }

    @Test
    public void multipleAddresses_work() throws Exception {

        String email = "naga-address-"
                + UUID.randomUUID().toString().replace("-", "")
                + "@example.com";

        String createdUid = null;

        try {

            // 1. 테스트용 Firebase 회원 생성
            AuthResult authResult = await(
                    auth.createUserWithEmailAndPassword(
                            email,
                            PASSWORD
                    )
            );

            FirebaseUser createdUser = authResult.getUser();
            assertNotNull(createdUser);

            createdUid = createdUser.getUid();

            final String uid = createdUid;

            DocumentReference userRef = db
                    .collection(FirestorePaths.USERS)
                    .document(uid);

            DocumentReference privateRef =
                    FirestorePaths.privateInfo(db, uid);

            // 2. 테스트용 회원 기본정보 생성
            Map<String, Object> userData = new HashMap<>();

            userData.put("role", "parent");
            userData.put("name", "주소테스트보호자");
            userData.put("accepts_requests", false);
            userData.put("home_geo", null);
            userData.put("profile_img", null);

            await(userRef.set(userData));

            // 3. 테스트용 개인정보 문서 생성
            Map<String, Object> privateData = new HashMap<>();

            privateData.put("email", email);
            privateData.put("phone", null);
            privateData.put(
                    "addresses",
                    new HashMap<String, Object>()
            );
            privateData.put(
                    "notification_settings",
                    new HashMap<String, Boolean>()
            );
            privateData.put(
                    "consents",
                    new HashMap<String, Object>()
            );

            await(privateRef.set(privateData));

            // 테스트용 주소 좌표
            GeoPoint homeGeo = new GeoPoint(
                    37.5665, 126.9780
            );

            GeoPoint officeGeo = new GeoPoint(
                    37.4979, 127.0276
            );

            GeoPoint updatedOfficeGeo = new GeoPoint(
                    37.4985, 127.0280
            );

            // 4. 첫 번째 주소 등록
            String homeId = await(
                    repository.addAddress(
                            uid,
                            "집",
                            "서울특별시 중구 세종대로",
                            "101호",
                            homeGeo
                    )
            );

            assertNotNull(homeId);

            Map<String, UserPrivate.Address> addresses =
                    getAddresses(uid);

            assertEquals(1, addresses.size());
            assertTrue(addresses.get(homeId).is_primary);
            assertEquals(
                    "집",
                    addresses.get(homeId).nickname
            );

            assertHomeGeo(userRef, homeGeo);

            // 5. 두 번째 주소 등록
            String officeId = await(
                    repository.addAddress(
                            uid,
                            "회사",
                            "서울특별시 강남구 테헤란로",
                            null,
                            officeGeo
                    )
            );

            assertNotNull(officeId);

            addresses = getAddresses(uid);

            assertEquals(2, addresses.size());
            assertTrue(addresses.get(homeId).is_primary);
            assertFalse(addresses.get(officeId).is_primary);

            assertHomeGeo(userRef, homeGeo);

            // 6. 두 번째 주소를 대표 주소로 변경
            await(
                    repository.setPrimaryAddress(
                            uid,
                            officeId
                    )
            );

            addresses = getAddresses(uid);

            assertFalse(addresses.get(homeId).is_primary);
            assertTrue(addresses.get(officeId).is_primary);

            assertHomeGeo(userRef, officeGeo);

            // 7. 대표 주소의 정보와 좌표 수정
            await(
                    repository.updateAddress(
                            uid,
                            officeId,
                            "새 회사",
                            "서울특별시 강남구 테헤란로",
                            "202호",
                            updatedOfficeGeo
                    )
            );

            addresses = getAddresses(uid);

            assertEquals(
                    "새 회사",
                    addresses.get(officeId).nickname
            );

            assertEquals(
                    "202호",
                    addresses.get(officeId).detail
            );

            assertTrue(addresses.get(officeId).is_primary);

            assertEquals(
                    updatedOfficeGeo,
                    addresses.get(officeId).geo
            );

            assertHomeGeo(userRef, updatedOfficeGeo);

            // 8. 대표 주소 삭제는 실패해야 함
            assertTaskFails(
                    repository.deleteAddress(
                            uid,
                            officeId
                    )
            );

            assertEquals(2, getAddresses(uid).size());

            // 9. 일반 주소 삭제는 성공해야 함
            await(
                    repository.deleteAddress(
                            uid,
                            homeId
                    )
            );

            addresses = getAddresses(uid);

            assertEquals(1, addresses.size());
            assertFalse(addresses.containsKey(homeId));
            assertTrue(addresses.get(officeId).is_primary);

            // 10. 마지막 남은 주소 삭제는 실패해야 함
            assertTaskFails(
                    repository.deleteAddress(
                            uid,
                            officeId
                    )
            );

            assertEquals(1, getAddresses(uid).size());
            assertHomeGeo(userRef, updatedOfficeGeo);

            Log.d(
                    TAG,
                    "다중 주소 추가·수정·대표 변경·삭제 테스트 성공"
            );

        } finally {

            // 이번 테스트에서 생성한 데이터만 정리
            if (createdUid != null) {

                try {
                    await(
                            FirestorePaths.privateInfo(
                                    db,
                                    createdUid
                            ).delete()
                    );
                } catch (Exception e) {
                    Log.w(TAG, "개인정보 정리 실패", e);
                }

                try {
                    await(
                            db.collection(FirestorePaths.USERS)
                                    .document(createdUid)
                                    .delete()
                    );
                } catch (Exception e) {
                    Log.w(TAG, "회원 문서 정리 실패", e);
                }

                try {
                    FirebaseUser currentUser =
                            auth.getCurrentUser();

                    if (currentUser != null
                            && createdUid.equals(
                            currentUser.getUid()
                    )) {
                        await(currentUser.delete());
                    }
                } catch (Exception e) {
                    Log.w(TAG, "테스트 계정 정리 실패", e);
                }

                auth.signOut();
            }
        }
    }
}
