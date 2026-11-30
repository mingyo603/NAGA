package com.example.naga.data.common.model;

/** 알림을 눌렀을 때 이동할 대상의 종류. ref_id와 함께 쓴다. */
public enum RefType {
    PICKUP,     // ref_id = daily_pickups 문서 ID
    CHAT_ROOM,  // ref_id = chat_rooms 문서 ID
    CHILD,      // ref_id = children 문서 ID
    TEACHER_REQUEST,  // ref_id = 신청한 교사 UID (교사 가입 신청 → 교사 가입 요청 목록)
    KINDERGARTEN      // ref_id = kindergartens 문서 ID (교사 원 가입 결과 → 승인: 교사 홈 / 거절: 재신청)
}