package com.example.naga;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public class ReceivedRequestStore {

    // 대기·수락 상태를 모두 보관하는 검증 데이터
    private static final List<ReceivedRequest> allRequests =
            new ArrayList<>();

    private static boolean initialized = false;

    private static void initializeTestData() {

        if (initialized) {
            return;
        }

        initialized = true;

        TimeZone korea = TimeZone.getTimeZone("Asia/Seoul");
        Calendar testDate = Calendar.getInstance(korea);

        // 오후 4시가 지났다면 다음 날을 검증 날짜로 사용
        if (testDate.get(Calendar.HOUR_OF_DAY) >= 16) {
            testDate.add(Calendar.DAY_OF_MONTH, 1);
        }

        SimpleDateFormat dateKeyFormat =
                new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        dateKeyFormat.setTimeZone(korea);

        SimpleDateFormat idDateFormat =
                new SimpleDateFormat("yyyyMMdd", Locale.US);
        idDateFormat.setTimeZone(korea);

        SimpleDateFormat displayFormat =
                new SimpleDateFormat(
                        "M월 d일 (E) a h:mm",
                        Locale.KOREAN
                );
        displayFormat.setTimeZone(korea);

        String dateKey = dateKeyFormat.format(testDate.getTime());
        String dateId = idDateFormat.format(testDate.getTime());

        // 요청 1: 요청 엄마 → 도우미
        Calendar timeA = (Calendar) testDate.clone();
        timeA.set(Calendar.HOUR_OF_DAY, 16);
        timeA.set(Calendar.MINUTE, 0);
        timeA.set(Calendar.SECOND, 0);
        timeA.set(Calendar.MILLISECOND, 0);

        ReceivedRequest requestA = new ReceivedRequest(
                DemoScenarioData.CHILD_A_ID + "_" + dateId,
                DemoScenarioData.MOM_NAME,
                "요",
                DemoScenarioData.CHILD_A_NAME,
                "아",
                displayFormat.format(timeA.getTime()),
                "요청 엄마의 테스트 집",
                "아이A 하원 부탁드립니다.",
                "거리 미연동",
                "요청 후 60분 만료 (테스트)",
                true
        );

        requestA.requesterUid = DemoScenarioData.MOM_UID;
        requestA.childId = DemoScenarioData.CHILD_A_ID;
        requestA.targetUid = DemoScenarioData.HELPER_UID;
        requestA.guardianUid = DemoScenarioData.MOM_UID;
        requestA.originalGuardianUid = null;
        requestA.pickupDateKey = dateKey;
        requestA.pickupTimeMillis = timeA.getTimeInMillis();
        requestA.pickupStatus = DemoScenarioData.PICKUP_WAITING;
        requestA.requestStatus = DemoScenarioData.REQUEST_PENDING;
        requestA.targetResponse = DemoScenarioData.RESPONSE_WAITING;

        allRequests.add(requestA);

        // 요청 2: 요청 엄마2 → 도우미
        Calendar timeC = (Calendar) testDate.clone();
        timeC.set(Calendar.HOUR_OF_DAY, 17);
        timeC.set(Calendar.MINUTE, 0);
        timeC.set(Calendar.SECOND, 0);
        timeC.set(Calendar.MILLISECOND, 0);

        ReceivedRequest requestC = new ReceivedRequest(
                DemoScenarioData.CHILD_C_ID + "_" + dateId,
                DemoScenarioData.MOM2_NAME,
                "요",
                DemoScenarioData.CHILD_C_NAME,
                "아",
                displayFormat.format(timeC.getTime()),
                "요청 엄마2의 테스트 집",
                "아이C 하원 부탁드립니다.",
                "거리 미연동",
                "요청 후 60분 만료 (테스트)",
                true
        );

        requestC.requesterUid = DemoScenarioData.MOM2_UID;
        requestC.childId = DemoScenarioData.CHILD_C_ID;
        requestC.targetUid = DemoScenarioData.HELPER_UID;
        requestC.guardianUid = DemoScenarioData.MOM2_UID;
        requestC.originalGuardianUid = null;
        requestC.pickupDateKey = dateKey;
        requestC.pickupTimeMillis = timeC.getTimeInMillis();
        requestC.pickupStatus = DemoScenarioData.PICKUP_WAITING;
        requestC.requestStatus = DemoScenarioData.REQUEST_PENDING;
        requestC.targetResponse = DemoScenarioData.RESPONSE_WAITING;

        allRequests.add(requestC);
    }

    // 아직 대기 중인 요청만 반환
    public static synchronized List<ReceivedRequest>
    getPendingRequests() {

        initializeTestData();

        List<ReceivedRequest> result = new ArrayList<>();

        for (ReceivedRequest request : allRequests) {
            if (request.requestStatus
                    == DemoScenarioData.REQUEST_PENDING
                    && request.targetResponse
                    == DemoScenarioData.RESPONSE_WAITING) {
                result.add(request);
            }
        }

        return result;
    }

    // 홈 화면에 보여줄 첫 번째 대기 요청
    public static synchronized ReceivedRequest
    getFirstPendingRequest() {

        List<ReceivedRequest> pending = getPendingRequests();

        if (pending.isEmpty()) {
            return null;
        }

        return pending.get(0);
    }

    // 수락한 요청도 보관하고 조회할 수 있도록 함
    public static synchronized List<ReceivedRequest>
    getAcceptedRequests() {

        initializeTestData();

        List<ReceivedRequest> result = new ArrayList<>();

        for (ReceivedRequest request : allRequests) {
            if (request.requestStatus
                    == DemoScenarioData.REQUEST_ACCEPTED) {
                result.add(request);
            }
        }

        return result;
    }

    // 검증용 요청 수락 처리
    public static synchronized boolean acceptRequest(String requestId) {

        initializeTestData();

        ReceivedRequest selected = null;

        // 수락할 요청 찾기
        for (ReceivedRequest request : allRequests) {
            if (request.id.equals(requestId)) {
                selected = request;
                break;
            }
        }

        if (selected == null
                || selected.requestStatus != DemoScenarioData.REQUEST_PENDING
                || selected.targetResponse != DemoScenarioData.RESPONSE_WAITING
                || selected.pickupStatus != DemoScenarioData.PICKUP_WAITING
                || !DemoScenarioData.CURRENT_USER_UID.equals(selected.targetUid)) {
            return false;
        }

        // 같은 날 이미 맡은 대리 하원이 있는지 확인
        for (ReceivedRequest request : allRequests) {
            if (request.requestStatus == DemoScenarioData.REQUEST_ACCEPTED
                    && DemoScenarioData.CURRENT_USER_UID.equals(request.guardianUid)
                    && request.pickupDateKey.equals(selected.pickupDateKey)) {
                return false;
            }
        }

        // 실제 백엔드 수락 상태값에 맞춰 변경
        selected.originalGuardianUid = selected.guardianUid;
        selected.guardianUid = DemoScenarioData.CURRENT_USER_UID;
        selected.requestStatus = DemoScenarioData.REQUEST_ACCEPTED;
        selected.targetResponse = DemoScenarioData.RESPONSE_ACCEPTED;
        selected.isNew = false;

        // 요청 수락 후 채팅방을 한 번 생성하고 ID 저장
        selected.chatRoomId =
                ChatDemoStore.createRoomForAcceptedRequest(selected);

        return true;

    }


    // 현재 로그인한 테스트 사용자가 이 요청을 취소할 수 있는지 확인
    public static synchronized boolean canCancelAcceptedRequest(
            String requestId
    ) {


        initializeTestData();

        // 수락한 도우미만 하원 전날까지 취소 가능
        if (!canCancelAcceptedRequest(requestId)) {
            return false;
        }


        // 한국 시간 기준 내일 0시
        Calendar tomorrow = Calendar.getInstance(
                TimeZone.getTimeZone("Asia/Seoul")
        );
        tomorrow.set(Calendar.HOUR_OF_DAY, 0);
        tomorrow.set(Calendar.MINUTE, 0);
        tomorrow.set(Calendar.SECOND, 0);
        tomorrow.set(Calendar.MILLISECOND, 0);
        tomorrow.add(Calendar.DAY_OF_MONTH, 1);


        for (ReceivedRequest request : allRequests) {

            if (!requestId.equals(request.id)) {
                continue;
            }


            return request.requestStatus
                    == DemoScenarioData.REQUEST_ACCEPTED
                    && request.pickupStatus
                    == DemoScenarioData.PICKUP_WAITING
                    && DemoScenarioData.CURRENT_USER_UID.equals(
                    request.guardianUid
            )
                    && request.originalGuardianUid != null
                    && request.pickupTimeMillis >= tomorrow.getTimeInMillis();

        }

        return false;
    }


    // 로컬 테스트용: 수락한 대리 하원 요청 취소
        public static synchronized boolean cancelAcceptedRequest(
                String requestId
        ) {

            initializeTestData();

            if (requestId == null) {
                return false;
            }

            for (ReceivedRequest request : allRequests) {

                if (!requestId.equals(request.id)) {
                    continue;
                }

                // 수락된 요청인지 확인
                if (request.requestStatus
                        != DemoScenarioData.REQUEST_ACCEPTED) {
                    return false;
                }

                // 하원 출발 전인지 확인
                if (request.pickupStatus
                        != DemoScenarioData.PICKUP_WAITING) {
                    return false;
                }

                // 현재 사용자가 맡은 요청인지 확인
                if (!DemoScenarioData.CURRENT_USER_UID.equals(
                        request.guardianUid)) {
                    return false;
                }

                // 원래 보호자가 있는지 확인
                if (request.originalGuardianUid == null) {
                    return false;
                }

                // 요청 취소 상태로 변경
                request.requestStatus =
                        DemoScenarioData.REQUEST_CANCELED;

                // 원래 보호자로 복원
                request.guardianUid =
                        request.originalGuardianUid;

                return true;
            }

            return false;
        }

    }

