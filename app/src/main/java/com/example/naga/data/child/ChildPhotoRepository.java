package com.example.naga.data.child;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.ChildPhoto;

import android.util.Base64;
import com.google.firebase.functions.FirebaseFunctions;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.List;
import java.util.HashMap;
import java.util.Map;

public class ChildPhotoRepository {

    private final FirebaseAuth firebaseAuth;
    private final FirebaseFirestore db;
    private final ChildRepository childRepository;
    private final FirebaseFunctions functions;

    public ChildPhotoRepository() {
        this(FirebaseAuth.getInstance(), FirebaseFirestore.getInstance(),
                new ChildRepository());
    }

    // 별도 FirebaseApp에 연결한 테스트 인스턴스를 주입할 수 있다.
    public ChildPhotoRepository(FirebaseAuth firebaseAuth, FirebaseFirestore db,
                                ChildRepository childRepository) {
        this(firebaseAuth, db, childRepository, childRepository.photoFunctions());
    }

    public ChildPhotoRepository(FirebaseAuth firebaseAuth, FirebaseFirestore db,
                                ChildRepository childRepository, FirebaseFunctions functions) {
        this.functions = functions;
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

    // 참조값만 저장하던 기존 API는 더 이상 허용하지 않는다.
    @Deprecated
    public Task<String> addChildPhoto(String childId, String imageRef) {
        return error("saveStoredChildPhoto를 사용해주세요.");
    }

    @Deprecated
    public Task<Void> deleteChildPhoto(String childId, String photoId) {
        return error("deleteStoredChildPhoto를 사용해주세요.");
    }

    // 실제 이미지 등록 및 교체: 원생별 고정 경로에 한 장만 저장한다.
    public Task<Void> saveStoredChildPhoto(String childId, byte[] imageBytes) {
        return saveStoredChildPhotoInternal(childId, imageBytes, null);
    }

    public Task<Void> saveStoredChildPhoto(String childId, byte[] imageBytes, boolean useAsProfile) {
        return saveStoredChildPhotoInternal(childId, imageBytes, useAsProfile);
    }

    private Task<Void> saveStoredChildPhotoInternal(String childId, byte[] imageBytes, Boolean useAsProfile) {
        if (firebaseAuth.getCurrentUser() == null || isBlank(childId)) {
            return error("로그인 및 아이 ID가 필요합니다.");
        }
        if (imageBytes == null || imageBytes.length == 0 || imageBytes.length > 2 * 1024 * 1024) {
            return error("사진은 2MB 이하로 선택해주세요.");
        }
        Map<String, Object> data = new HashMap<>();
        data.put("childId", childId);
        data.put("imageBase64", Base64.encodeToString(imageBytes, Base64.NO_WRAP));
        if (useAsProfile != null) data.put("useAsProfile", useAsProfile);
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

    public Task<Void> setStoredChildPhotoAsProfile(String childId, boolean enabled) {
        if (firebaseAuth.getCurrentUser() == null || isBlank(childId)) {
            return error("로그인 및 아이 ID가 필요합니다.");
        }
        Map<String, Object> data = new HashMap<>();
        data.put("childId", childId);
        data.put("enabled", enabled);
        return photoFunctions().getHttpsCallable("setChildPhotoProfile").call(data)
                .onSuccessTask(result -> Tasks.<Void>forResult(null));
    }

    public Task<byte[]> readParentProfilePhoto(String parentUid) {
        if (firebaseAuth.getCurrentUser() == null || isBlank(parentUid)) {
            return error("로그인 및 회원 ID가 필요합니다.");
        }
        Map<String, Object> data = new HashMap<>();
        data.put("parentUid", parentUid);
        return photoFunctions().getHttpsCallable("readParentProfilePhoto").call(data)
                .onSuccessTask(result -> {
                    Object value = ((Map<?, ?>) result.getData()).get("imageBase64");
                    return Tasks.forResult(value == null ? null : Base64.decode((String) value, Base64.DEFAULT));
                });
    }

    private FirebaseFunctions photoFunctions() {
        return functions;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private <T> Task<T> error(String message) {
        return Tasks.forException(new IllegalArgumentException(message));
    }
}