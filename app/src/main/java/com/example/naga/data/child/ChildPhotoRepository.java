package com.example.naga.data.child;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildPhoto;

import android.util.Base64;
import com.google.firebase.functions.FirebaseFunctions;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.List;
import java.util.HashMap;
import java.util.Map;

public class ChildPhotoRepository {

    private final FirebaseAuth firebaseAuth;
    private final FirebaseFirestore db;
    private final ChildRepository childRepository;

    public ChildPhotoRepository() {
        this(FirebaseAuth.getInstance(), FirebaseFirestore.getInstance(),
                new ChildRepository());
    }

    // 별도 FirebaseApp에 연결한 테스트 인스턴스를 주입할 수 있다.
    public ChildPhotoRepository(FirebaseAuth firebaseAuth, FirebaseFirestore db,
                                ChildRepository childRepository) {
        this.firebaseAuth = firebaseAuth;
        this.db = db;
        this.childRepository = childRepository;
    }

    private DocumentReference childRef(String childId) {
        return db.collection(FirestorePaths.CHILDREN).document(childId);
    }

    private CollectionReference photosCollection(String childId) {
        return childRef(childId).collection(FirestorePaths.PHOTOS);
    }

    // 사진 조회는 보호자 또는 해당 반 담당 교사만 허용한다.
    public Task<List<ChildPhoto>> getChildPhotos(String childId) {
        if (firebaseAuth.getCurrentUser() == null) {
            return error("로그인이 필요합니다.");
        }
        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }

        // ChildRepository.getChild()에서 보호자/담당 교사 권한을 확인한다.
        return childRepository.getChild(childId)
                .onSuccessTask(child -> photosCollection(childId)
                        .get()
                        .onSuccessTask(snapshot -> Tasks.forResult(
                                snapshot.toObjects(ChildPhoto.class))));
    }

    // 아이당 사진은 단 한 장. 등록과 대표 사진 설정을 같은 트랜잭션에서 수행한다.
    // 모든 앱의 사진 추가는 반드시 이 API를 거쳐야 한다.
    public Task<String> addChildPhoto(String childId, String imageRef) {
        FirebaseUser current = firebaseAuth.getCurrentUser();
        if (current == null) {
            return error("로그인이 필요합니다.");
        }
        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }
        if (isBlank(imageRef)) {
            return error("사진 참조 정보가 필요합니다.");
        }

        final String uid = current.getUid();
        final DocumentReference child = childRef(childId);
        final DocumentReference photo = photosCollection(childId).document();
        final String photoId = photo.getId();
        final String trimmedImageRef = imageRef.trim();

        // 이전 데이터 중 대표 사진 ID만 누락된 사진 문서가 있으면 추가 등록을 막는다.
        // 동시 등록 경쟁은 아래 child 문서 트랜잭션이 방지한다.
        return photosCollection(childId).limit(1).get().onSuccessTask(existing -> {
            if (!existing.isEmpty()) {
                return error("아이 사진은 1장만 등록할 수 있습니다. 기존 사진을 삭제해주세요.");
            }
            return db.runTransaction(transaction -> {
                DocumentSnapshot snapshot = transaction.get(child);
                Child childData = snapshot.toObject(Child.class);
                if (childData == null) {
                    throw new IllegalStateException("아이 정보를 찾을 수 없습니다.");
                }
                if (childData.guardian_ids == null
                        || !childData.guardian_ids.contains(uid)) {
                    throw new IllegalStateException("해당 아이의 보호자만 사진을 등록할 수 있습니다.");
                }
                if (!isBlank(childData.main_photo_id)) {
                    throw new IllegalStateException("아이 사진은 1장만 등록할 수 있습니다. 기존 사진을 삭제해주세요.");
                }

                // 같은 아이의 동시 등록은 child 문서 업데이트 충돌로 재시도되므로
                // 한 요청만 성공하고 나머지는 사진 1장 제한 검사에서 거부된다.
                Map<String, Object> photoData = new HashMap<>();
                photoData.put("image_ref", trimmedImageRef);
                photoData.put("registered_at", FieldValue.serverTimestamp());
                transaction.set(photo, photoData);
                transaction.update(child, "main_photo_id", photoId);
                return photoId;
            });
        });
    }

    // 대표 사진 삭제 시 main_photo_id를 함께 비운다.
    public Task<Void> deleteChildPhoto(String childId, String photoId) {
        FirebaseUser current = firebaseAuth.getCurrentUser();
        if (current == null) {
            return error("로그인이 필요합니다.");
        }
        if (isBlank(childId)) {
            return error("아이 ID가 필요합니다.");
        }
        if (isBlank(photoId)) {
            return error("사진 ID가 필요합니다.");
        }

        final String uid = current.getUid();
        final DocumentReference child = childRef(childId);
        final DocumentReference photo = photosCollection(childId).document(photoId);

        return db.<Void>runTransaction(transaction -> {
            DocumentSnapshot childSnapshot = transaction.get(child);
            DocumentSnapshot photoSnapshot = transaction.get(photo);
            Child childData = childSnapshot.toObject(Child.class);

            if (childData == null) {
                throw new IllegalStateException("아이 정보를 찾을 수 없습니다.");
            }
            if (childData.guardian_ids == null
                    || !childData.guardian_ids.contains(uid)) {
                throw new IllegalStateException("해당 아이의 보호자만 사진을 삭제할 수 있습니다.");
            }
            if (!photoSnapshot.exists()) {
                throw new IllegalStateException("삭제할 사진을 찾을 수 없습니다.");
            }

            if (photoId.equals(childData.main_photo_id)) {
                transaction.update(child, "main_photo_id", null);
            }
            transaction.delete(photo);
            return null;
        });
    }

    // 실제 이미지 등록 및 교체: 원생별 고정 경로에 한 장만 저장한다.
    public Task<Void> saveStoredChildPhoto(String childId, byte[] imageBytes) {
        if (firebaseAuth.getCurrentUser() == null || isBlank(childId)) {
            return error("로그인 및 아이 ID가 필요합니다.");
        }
        if (imageBytes == null || imageBytes.length == 0 || imageBytes.length > 2 * 1024 * 1024) {
            return error("사진은 2MB 이하로 선택해주세요.");
        }
        Map<String, Object> data = new HashMap<>();
        data.put("childId", childId);
        data.put("imageBase64", Base64.encodeToString(imageBytes, Base64.NO_WRAP));
        return photoFunctions().getHttpsCallable("saveChildPhoto").call(data)
                .onSuccessTask(result -> Tasks.<Void>forResult(null));
    }

    // 공개 다운로드 URL 대신 인증된 서버 함수에서 이미지 바이트를 받는다.
    public Task<byte[]> readStoredChildPhoto(String childId) {
        if (firebaseAuth.getCurrentUser() == null || isBlank(childId)) {
            return error("로그인 및 아이 ID가 필요합니다.");
        }
        Map<String, Object> data = new HashMap<>();
        data.put("childId", childId);
        return photoFunctions().getHttpsCallable("readChildPhoto").call(data)
                .onSuccessTask(result -> {
                    Object value = ((Map<?, ?>) result.getData()).get("imageBase64");
                    return Tasks.forResult(value == null ? null : Base64.decode((String) value, Base64.DEFAULT));
                });
    }

    public Task<Void> deleteStoredChildPhoto(String childId) {
        if (firebaseAuth.getCurrentUser() == null || isBlank(childId)) {
            return error("로그인 및 아이 ID가 필요합니다.");
        }
        Map<String, Object> data = new HashMap<>();
        data.put("childId", childId);
        return photoFunctions().getHttpsCallable("removeStoredChildPhoto").call(data)
                .onSuccessTask(result -> Tasks.<Void>forResult(null));
    }

    private FirebaseFunctions photoFunctions() {
        return FirebaseFunctions.getInstance("asia-northeast3");
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private <T> Task<T> error(String message) {
        return Tasks.forException(new IllegalArgumentException(message));
    }
}