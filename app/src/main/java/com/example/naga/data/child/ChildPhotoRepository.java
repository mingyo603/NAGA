package com.example.naga.data.child;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ChildPhoto;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ChildPhotoRepository {

    private final FirebaseAuth firebaseAuth;
    private final FirebaseFirestore db;

    public ChildPhotoRepository() {
        firebaseAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
    }

    // 로그인 여부 확인
    private boolean isLoggedIn() {
        return firebaseAuth.getCurrentUser() != null;
    }

    // 아이 사진 컬렉션
    // children/{childId}/photos
    private CollectionReference photosCollection(String childId) {
        return db.collection(FirestorePaths.CHILDREN)
                .document(childId)
                .collection(FirestorePaths.PHOTOS);
    }

    // 아이 사진 목록 조회
    // GET /children/{childId}/photos
    public Task<List<ChildPhoto>> getChildPhotos(String childId) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        return photosCollection(childId)
                .get()
                .onSuccessTask(querySnapshot ->
                        Tasks.forResult(
                                querySnapshot.toObjects(ChildPhoto.class)
                        )
                );
    }

    // 아이 사진 추가
    // POST /children/{childId}/photos/{photoId}
    public Task<String> addChildPhoto(
            String childId,
            String imageRef) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        if (isBlank(imageRef)) {
            return error("사진 참조 정보가 필요합니다.");
        }

        Map<String, Object> photoData = new HashMap<>();

        photoData.put("image_ref", imageRef.trim());

        photoData.put(
                "registered_at",
                FieldValue.serverTimestamp()
        );

        return photosCollection(childId)
                .add(photoData)
                .onSuccessTask(documentReference ->
                        Tasks.forResult(documentReference.getId())
                );
    }

    // 아이 사진 삭제
    // DELETE /children/{childId}/photos/{photoId}
    // 대표 사진인 경우 main_photo_id도 함께 정리
    public Task<Void> deleteChildPhoto(
            String childId,
            String photoId) {

        if (!isLoggedIn()) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        if (isBlank(photoId)) {
            return error("사진 ID가 필요합니다.");
        }

        DocumentReference childRef =
                db.collection(FirestorePaths.CHILDREN)
                        .document(childId);

        DocumentReference photoRef =
                photosCollection(childId)
                        .document(photoId);

        return db.<Void>runTransaction(transaction -> {

            // 아이 문서 확인
            com.google.firebase.firestore.DocumentSnapshot
                    childSnapshot = transaction.get(childRef);

            if (!childSnapshot.exists()) {
                throw new IllegalStateException(
                        "아이 정보를 찾을 수 없습니다."
                );
            }

            // 사진 문서 확인
            com.google.firebase.firestore.DocumentSnapshot
                    photoSnapshot = transaction.get(photoRef);

            if (!photoSnapshot.exists()) {
                throw new IllegalStateException(
                        "삭제할 사진을 찾을 수 없습니다."
                );
            }

            // 현재 대표 사진 ID 확인
            String mainPhotoId =
                    childSnapshot.getString("main_photo_id");

            // 삭제할 사진이 대표 사진인 경우 참조 해제
            if (photoId.equals(mainPhotoId)) {

                Map<String, Object> updates = new HashMap<>();

                updates.put("main_photo_id", null);

                transaction.update(childRef, updates);
            }

            // 사진 문서 삭제
            transaction.delete(photoRef);

            return null;
        });
    }

    // 빈 문자열 확인
    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    // 오류를 Task 형태로 반환
    private <T> Task<T> error(String message) {
        return Tasks.forException(
                new IllegalArgumentException(message)
        );
    }
}
