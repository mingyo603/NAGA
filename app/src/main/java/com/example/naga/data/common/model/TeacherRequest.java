package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;

/**
 * 교사 원 가입 신청 정보.
 *
 * Firestore 경로:
 * kindergartens/{kgId}/teacher_requests/{uid}
 *
 * status:
 * 0 = 승인 대기
 * 1 = 승인
 * 2 = 거절
 */
public class TeacherRequest {

    // 신청한 교사의 UID
    // collectionGroup("teacher_requests")에서 검색할 수 있도록
    // 실제 Firestore 필드로 저장한다.
    public String user_id;

    // 0: 대기, 1: 승인, 2: 거절
    public int status;

    // 신청 시각
    public Timestamp requested_at;

    // 승인 또는 거절 시각
    public Timestamp decided_at;

    // 승인 또는 거절을 처리한 교사의 UID
    public String decided_by;

    public TeacherRequest() {
    }
}