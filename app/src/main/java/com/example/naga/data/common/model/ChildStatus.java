package com.example.naga.data.common.model;

/** children.status 값 */
public final class ChildStatus {

    public static final int PENDING = 0;   // 승인 대기
    public static final int APPROVED = 1;  // 승인
    public static final int REJECTED = 2;  // 거절
    public static final int NOT_ENROLLED = 3;  // 원 미가입 (회원가입·아이 추가로 등록만 하고 아직 원 가입 신청 전)

    private ChildStatus() {
    }
}