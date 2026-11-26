package com.example.naga.data.kindergarten;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.functions.FirebaseFunctions;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 원 생성 및 초대코드 관리.
 *
 * 원 생성, 교사 소속 연결, 초대코드 생성 및 재발급은
 * Cloud Functions의 트랜잭션으로 처리한다.
 */
public class KindergartenManagementRepository {

    private final FirebaseAuth auth;
    private final FirebaseFunctions functions;

    public KindergartenManagementRepository() {
        this(FirebaseAuth.getInstance(), FirebaseFunctions.getInstance("asia-northeast3"));
    }

    public KindergartenManagementRepository(FirebaseAuth auth, FirebaseFunctions functions) {
        this.auth = auth;
        this.functions = functions;
    }

    /**
     * 새 원 만들기.
     *
     * 서버에서 교사 권한과 소속 여부를 확인하고
     * 초대코드 확보, 원 생성 및 교사 소속 연결을
     * 하나의 트랜잭션으로 처리한다.
     *
     * @return 생성된 원의 kgId
     */
    public Task<String> createKindergarten(
            String name,
            String address,
            GeoPoint geo) {

        if (auth.getCurrentUser() == null) {
            return error("로그인이 필요합니다.");
        }

        if (isBlank(name)) {
            return error("원 이름을 입력해주세요.");
        }

        if (isBlank(address)) {
            return error("원 주소를 입력해주세요.");
        }

        if (geo == null) {
            return error("원의 위치 좌표가 필요합니다.");
        }

        Map<String, Object> data = new HashMap<>();

        data.put("name", name.trim());
        data.put("address", address.trim());
        data.put("latitude", geo.getLatitude());
        data.put("longitude", geo.getLongitude());

        return functions
                .getHttpsCallable("createKindergarten")
                .call(data)
                .onSuccessTask(result ->
                        readString(
                                result.getData(),
                                "kg_id"
                        )
                );
    }

    /**
     * 소속 원의 초대코드 재발급.
     *
     * 서버에서 새로운 초대코드를 확보한 뒤
     * 기관 정보와 유효기간을 함께 갱신한다.
     *
     * @return 새 초대코드
     */
    public Task<String> regenerateInviteCode() {

        if (auth.getCurrentUser() == null) {
            return error("로그인이 필요합니다.");
        }

        return functions
                .getHttpsCallable(
                        "regenerateKindergartenInviteCode"
                )
                .call(Collections.emptyMap())
                .onSuccessTask(result ->
                        readString(
                                result.getData(),
                                "invite_code"
                        )
                );
    }

    private Task<String> readString(
            Object data,
            String key) {

        if (!(data instanceof Map)) {
            return error("서버 응답을 확인할 수 없습니다.");
        }

        Map<?, ?> response = (Map<?, ?>) data;

        Object value = response.get(key);

        if (!(value instanceof String)
                || isBlank((String) value)) {

            return error("서버 처리 결과가 올바르지 않습니다.");
        }

        String result = (String) value;

        if ("invite_code".equals(key)
                && !result.matches("[A-Z0-9]{6}")) {

            return error("초대코드 형식이 올바르지 않습니다.");
        }

        return Tasks.forResult(result);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static <T> Task<T> error(String message) {
        return Tasks.forException(
                new IllegalArgumentException(message)
        );
    }
}