package com.example.naga;

import java.util.ArrayList;
import java.util.List;

public class ReceivedRequestStore {

    // DB 연결 전 사용하는 임시 요청 목록
    private static final List<ReceivedRequest> pendingRequests =
            new ArrayList<>();

    private static boolean initialized = false;

    private static void initializeTestData() {

        if (initialized) {
            return;
        }

        initialized = true;

        // PickupActivity에서 사용하던 기존 테스트 데이터
        pendingRequests.add(new ReceivedRequest(
                "test_request_1",
                "김지현 · 지우 엄마",
                "지",
                "김지우 (만 5세)",
                "우",
                "10월 8일 (화) 오후 4:00",
                "햇살아파트 102동",
                "아이 데리 하원 부탁드려요!",
                "유치원으로부터 380m",
                "오후 8:00 만료",
                true
        ));

        pendingRequests.add(new ReceivedRequest(
                "test_request_2",
                "박소연 · 수아 엄마",
                "수",
                "박수아 (만 5세)",
                "아",
                "10월 9일 (수) 오후 5:00",
                "푸른아파트 203동",
                "하원 부탁드립니다.",
                "유치원으로부터 520m",
                "오후 9:00 만료",
                true
        ));
    }

    // 받은 요청 목록 가져오기
    public static synchronized List<ReceivedRequest>
    getPendingRequests() {

        initializeTestData();

        return new ArrayList<>(pendingRequests);
    }

    // 홈 카드에 보여줄 요청 1개 가져오기
    public static synchronized ReceivedRequest
    getFirstPendingRequest() {

        initializeTestData();

        if (pendingRequests.isEmpty()) {
            return null;
        }

        return pendingRequests.get(0);
    }

    // 테스트 요청 수락 처리
    public static synchronized boolean acceptRequest(
            String requestId
    ) {

        initializeTestData();

        for (int i = 0; i < pendingRequests.size(); i++) {

            ReceivedRequest request =
                    pendingRequests.get(i);

            if (request.id.equals(requestId)) {

                // 수락한 요청을 대기 목록에서 제거
                pendingRequests.remove(i);

                return true;
            }
        }

        return false;
    }
}

