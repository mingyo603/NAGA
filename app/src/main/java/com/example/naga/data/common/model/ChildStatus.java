package com.example.naga.data.common.model;

/** children.status 값 */
public final class ChildStatus {

    public static final int PENDING = 0;   // 승인 대기
    public static final int APPROVED = 1;  // 승인
    public static final int REJECTED = 2;  // 거절

    private ChildStatus() {
    }
}