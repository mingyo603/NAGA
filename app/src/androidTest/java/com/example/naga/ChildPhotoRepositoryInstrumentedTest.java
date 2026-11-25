package com.example.naga;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.child.ChildPhotoRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ChildPhoto;
import com.example.naga.data.common.model.ChildStatus;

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
import com.google.firebase.firestore.Source;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class ChildPhotoRepositoryInstrumentedTest {

    private static final String PASSWORD = "Test123456!";

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final ChildPhotoRepository repository = new ChildPhotoRepository();

    private <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }

    private DocumentSnapshot read(DocumentReference ref) throws Exception {
        return await(ref.get(Source.SERVER));
    }

    @Test(timeout = 180000)
    public void childPhotoSinglePhotoPolicy_works() throws Exception {
        String testId = UUID.randomUUID().toString().replace("-", "");
        String email = "naga-photo-" + testId + "@example.com";
        String childId = "part_a_test_child_" + testId;
        String uid = null;
        boolean testPassed = false;
        List<String> cleanupErrors = new ArrayList<>();

        DocumentReference childRef = db.collection(FirestorePaths.CHILDREN)
                .document(childId);
        CollectionReference photosRef = childRef.collection(FirestorePaths.PHOTOS);

        try {
            auth.signOut();
            AuthResult result = await(auth.createUserWithEmailAndPassword(email, PASSWORD));
            FirebaseUser testUser = result.getUser();
            assertNotNull(testUser);
            uid = testUser.getUid();

            // 새 Repository의 권한 검증에 맞춰 실제 보호자 UID를 등록한다.
            Map<String, Object> childData = new HashMap<>();
            childData.put("name", "사진테스트아이");
            childData.put("status", ChildStatus.APPROVED);
            childData.put("guardian_ids", Collections.singletonList(uid));
            childData.put("main_photo_id", null);
            await(childRef.set(childData));

            String firstImageRef = "test/photos/" + testId + "/photo1.jpg";
            String firstId = await(repository.addChildPhoto(childId, firstImageRef));
            assertNotNull(firstId);
            assertFalse(firstId.isEmpty());

            DocumentReference firstRef = photosRef.document(firstId);
            assertTrue(read(firstRef).exists());
            assertEquals(firstImageRef, read(firstRef).getString("image_ref"));
            assertNotNull(read(firstRef).getTimestamp("registered_at"));
            // 한 장이므로 등록 즉시 대표 사진이 되어야 한다.
            assertEquals(firstId, read(childRef).getString("main_photo_id"));

            List<ChildPhoto> photos = await(repository.getChildPhotos(childId));
            assertEquals(1, photos.size());
            assertEquals(firstId, photos.get(0).photo_id);

            // 두 번째 사진 등록은 거부하며 기존 대표 사진을 변경하지 않는다.
            assertTaskFails(repository.addChildPhoto(
                    childId, "test/photos/" + testId + "/photo2.jpg"));
            assertEquals(1, await(repository.getChildPhotos(childId)).size());
            assertEquals(firstId, read(childRef).getString("main_photo_id"));

            // 대표 사진 삭제 시 사진 문서와 참조가 모두 정리된다.
            await(repository.deleteChildPhoto(childId, firstId));
            assertFalse(read(firstRef).exists());
            assertNull(read(childRef).getString("main_photo_id"));
            assertTrue(await(repository.getChildPhotos(childId)).isEmpty());

            // 삭제 후에는 새 사진 1장을 다시 등록할 수 있다.
            String replacementRef = "test/photos/" + testId + "/replacement.jpg";
            String replacementId = await(repository.addChildPhoto(childId, replacementRef));
            assertEquals(replacementId, read(childRef).getString("main_photo_id"));
            assertEquals(1, await(repository.getChildPhotos(childId)).size());
            assertEquals(replacementRef,
                    read(photosRef.document(replacementId)).getString("image_ref"));

            // 존재하지 않는 아이에게 사진을 등록할 수 없다.
            assertTaskFails(repository.addChildPhoto(
                    "missing_child_" + testId, "test/missing.jpg"));

            testPassed = true;
        } finally {
            try {
                for (QueryDocumentSnapshot doc : await(photosRef.get(Source.SERVER))) {
                    safeDelete(doc.getReference(), cleanupErrors);
                }
            } catch (Exception e) {
                cleanupErrors.add("사진 목록 정리 실패: " + e.getMessage());
            }
            safeDelete(childRef, cleanupErrors);

            if (uid != null) {
                try {
                    FirebaseUser current = auth.getCurrentUser();
                    if (current == null || !uid.equals(current.getUid())) {
                        current = await(auth.signInWithEmailAndPassword(email, PASSWORD))
                                .getUser();
                    }
                    if (current == null || !uid.equals(current.getUid())) {
                        cleanupErrors.add("테스트 계정 UID 불일치");
                    } else {
                        await(current.delete());
                    }
                } catch (Exception e) {
                    cleanupErrors.add("Auth 계정 정리 실패: " + e.getMessage());
                }
            }
            auth.signOut();
            if (testPassed && !cleanupErrors.isEmpty()) {
                fail("기능 테스트는 성공했으나 데이터 정리에 실패했습니다: " + cleanupErrors);
            }
        }
    }

    private void assertTaskFails(Task<?> task) throws Exception {
        try {
            await(task);
        } catch (ExecutionException e) {
            assertNotNull(e.getCause());
            return;
        }
        fail("실패해야 하는 작업이 성공했습니다.");
    }

    private void safeDelete(DocumentReference ref, List<String> errors) {
        try {
            await(ref.delete());
        } catch (Exception e) {
            errors.add(ref.getPath() + ": " + e.getMessage());
        }
    }
}