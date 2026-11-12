package com.example.naga;

import static org.junit.Assert.*;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.child.ChildPhotoRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ChildPhoto;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class ChildPhotoRepositoryInstrumentedTest {

    private static final String TAG = "NAGA_CHILD_PHOTO_TEST";
    private static final String PASSWORD = "Test123456!";

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db =
            FirebaseFirestore.getInstance();

    private final ChildPhotoRepository repository =
            new ChildPhotoRepository();

    private <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }

    private DocumentSnapshot read(DocumentReference ref)
            throws Exception {
        return await(ref.get(Source.SERVER));
    }

    @Test(timeout = 180000)
    public void childPhotoAddReadDelete_works() throws Exception {

        String testId = UUID.randomUUID()
                .toString()
                .replace("-", "");

        String testEmail =
                "naga-photo-" + testId + "@example.com";

        String childId = "part_a_test_child_" + testId;

        String testUid = null;
        boolean testPassed = false;

        List<String> cleanupErrors = new ArrayList<>();

        DocumentReference childRef =
                db.collection(FirestorePaths.CHILDREN)
                        .document(childId);

        CollectionReference photosRef =
                childRef.collection(FirestorePaths.PHOTOS);

        try {

            // 1. 테스트용 Firebase 계정 생성
            auth.signOut();

            AuthResult authResult = await(
                    auth.createUserWithEmailAndPassword(
                            testEmail,
                            PASSWORD
                    )
            );

            FirebaseUser testUser = authResult.getUser();

            assertNotNull(testUser);

            testUid = testUser.getUid();

            // 2. 테스트용 아이 문서 생성
            Map<String, Object> childData = new HashMap<>();

            childData.put("name", "사진테스트아이");
            childData.put("status", 1);
            childData.put("main_photo_id", null);

            await(childRef.set(childData));

            // 3. 첫 번째 사진 추가
            // 실제 이미지가 아닌 가상 참조 문자열 사용
            String firstImageRef =
                    "test/photos/" + testId + "/photo1.jpg";

            String firstPhotoId = await(
                    repository.addChildPhoto(
                            childId,
                            firstImageRef
                    )
            );

            assertNotNull(firstPhotoId);
            assertFalse(firstPhotoId.isEmpty());

            DocumentReference firstPhotoRef =
                    photosRef.document(firstPhotoId);

            DocumentSnapshot firstPhotoSnapshot =
                    read(firstPhotoRef);

            assertTrue(firstPhotoSnapshot.exists());

            assertEquals(
                    firstImageRef,
                    firstPhotoSnapshot.getString("image_ref")
            );

            assertNotNull(
                    firstPhotoSnapshot.getTimestamp("registered_at")
            );

            // 4. 첫 번째 사진을 대표 사진으로 설정
            await(childRef.update(
                    "main_photo_id",
                    firstPhotoId
            ));

            assertEquals(
                    firstPhotoId,
                    read(childRef).getString("main_photo_id")
            );

            // 5. 두 번째 사진 추가
            String secondImageRef =
                    "test/photos/" + testId + "/photo2.jpg";

            String secondPhotoId = await(
                    repository.addChildPhoto(
                            childId,
                            secondImageRef
                    )
            );

            assertNotNull(secondPhotoId);

            // 6. 아이 사진 목록 조회
            List<ChildPhoto> photos = await(
                    repository.getChildPhotos(childId)
            );

            assertEquals(2, photos.size());

            assertTrue(
                    containsPhoto(photos, firstPhotoId)
            );

            assertTrue(
                    containsPhoto(photos, secondPhotoId)
            );

            // 7. 대표 사진이 아닌 두 번째 사진 삭제
            await(
                    repository.deleteChildPhoto(
                            childId,
                            secondPhotoId
                    )
            );

            assertFalse(
                    read(photosRef.document(secondPhotoId))
                            .exists()
            );

            // 일반 사진 삭제 시 대표 사진은 유지
            assertEquals(
                    firstPhotoId,
                    read(childRef).getString("main_photo_id")
            );

            // 8. 대표 사진 삭제
            await(
                    repository.deleteChildPhoto(
                            childId,
                            firstPhotoId
                    )
            );

            assertFalse(
                    read(firstPhotoRef).exists()
            );

            // 대표 사진 참조가 null로 변경됐는지 확인
            DocumentSnapshot updatedChild =
                    read(childRef);

            assertTrue(updatedChild.exists());

            assertNull(
                    updatedChild.getString("main_photo_id")
            );

            // 9. 사진 목록이 비었는지 확인
            List<ChildPhoto> remainingPhotos = await(
                    repository.getChildPhotos(childId)
            );

            assertTrue(remainingPhotos.isEmpty());

            Log.d(TAG, "사진 추가·조회·삭제 테스트 통과");

            testPassed = true;

        } finally {

            // 10. 남아 있는 테스트 사진 문서 삭제
            try {
                QuerySnapshot remaining =
                        await(photosRef.get(Source.SERVER));

                for (QueryDocumentSnapshot document
                        : remaining) {

                    safeDelete(
                            document.getReference(),
                            cleanupErrors
                    );
                }

            } catch (Exception e) {
                cleanupErrors.add(
                        "사진 목록 정리 실패: "
                                + e.getMessage()
                );
            }

            // 11. 테스트 아이 문서 삭제
            safeDelete(childRef, cleanupErrors);

            // 12. 이번 테스트에서 생성한 Auth 계정 삭제
            if (testUid != null) {

                try {
                    FirebaseUser currentUser =
                            auth.getCurrentUser();

                    if (currentUser == null
                            || !testUid.equals(currentUser.getUid())) {

                        AuthResult loginResult = await(
                                auth.signInWithEmailAndPassword(
                                        testEmail,
                                        PASSWORD
                                )
                        );

                        currentUser = loginResult.getUser();
                    }

                    if (currentUser == null
                            || !testUid.equals(currentUser.getUid())) {

                        cleanupErrors.add(
                                "테스트 Auth 계정 UID가 일치하지 않습니다."
                        );

                    } else {
                        await(currentUser.delete());
                    }

                } catch (Exception e) {
                    cleanupErrors.add(
                            "Auth 계정 정리 실패: "
                                    + e.getMessage()
                    );
                }
            }

            auth.signOut();

            if (!cleanupErrors.isEmpty()) {

                Log.e(
                        TAG,
                        "테스트 데이터 정리 오류: "
                                + cleanupErrors
                );

                if (testPassed) {
                    fail(
                            "기능 테스트는 성공했으나 "
                                    + "데이터 정리에 실패했습니다: "
                                    + cleanupErrors
                    );
                }
            }
        }
    }

    // 사진 목록에 특정 photoId가 있는지 확인
    private boolean containsPhoto(
            List<ChildPhoto> photos,
            String photoId) {

        for (ChildPhoto photo : photos) {

            if (photoId.equals(photo.photo_id)) {
                return true;
            }
        }

        return false;
    }

    // 테스트 문서 안전하게 정리
    private void safeDelete(
            DocumentReference reference,
            List<String> errors) {

        try {
            await(reference.delete());

        } catch (Exception e) {

            errors.add(
                    reference.getPath()
                            + ": "
                            + e.getMessage()
            );
        }
    }
}
