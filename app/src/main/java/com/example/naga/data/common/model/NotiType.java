package com.example.naga.data.common.model;

/**
 * 알림 종류. Firestore에는 이름 문자열("PICKUP_REQUEST")로 저장된다.
 * users/{uid}/private/info 의 notification_settings 키와 같은 값을 쓴다 (파트 A와 공유).
 */
public enum NotiType {
    // 보호자
    PICKUP_REQUEST,   // 하원 요청을 받음
    PICKUP_ACCEPTED,  // 내 요청이 수락됨
    PICKUP_CANCELED,  // 하원 요청이 취소됨
    HANDOVER,         // 인계 완료
    CHAT,              // 새 채팅 메시지

    // 교사
    JOIN_REQUEST,             // 가입 요청 (원생 가입 요청 / 교사 원 가입 신청)
    PICKUP_GUARDIAN_CHANGED, // 당일 하원 담당자 변경

    // 보호자·교사 공통
    JOIN_RESULT               // 가입 결과 (보호자: 원생 가입 승인·거절 / 교사: 원 가입 승인·거절)
}