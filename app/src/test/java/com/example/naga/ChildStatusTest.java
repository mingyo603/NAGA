package com.example.naga;

import com.example.naga.data.common.model.ChildStatus;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

public class ChildStatusTest {

    // 가입 요청의 최초 상태는 승인 대기(0)
    @Test
    public void pendingStatus_isZero() {
        assertEquals(0, ChildStatus.PENDING);
    }

    // 가입 승인 상태는 1
    @Test
    public void approvedStatus_isOne() {
        assertEquals(1, ChildStatus.APPROVED);
    }

    // 가입 거절 상태는 2
    @Test
    public void rejectedStatus_isTwo() {
        assertEquals(2, ChildStatus.REJECTED);
    }

    // 세 상태값은 서로 달라야 함
    @Test
    public void childStatuses_areDistinct() {
        assertNotEquals(ChildStatus.PENDING, ChildStatus.APPROVED);
        assertNotEquals(ChildStatus.PENDING, ChildStatus.REJECTED);
        assertNotEquals(ChildStatus.APPROVED, ChildStatus.REJECTED);
    }
}
