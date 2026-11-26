package com.example.naga;

import com.example.naga.data.common.model.ChildStatus;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;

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

    // 원 미가입 상태는 3 (서버 registerChild·requestEnrollment의 NOT_ENROLLED와 같아야 함)
    @Test
    public void notEnrolledStatus_isThree() {
        assertEquals(3, ChildStatus.NOT_ENROLLED);
    }

    // 네 상태값은 서로 달라야 함
    @Test
    public void childStatuses_areDistinct() {
        Set<Integer> statuses = new HashSet<>();
        statuses.add(ChildStatus.PENDING);
        statuses.add(ChildStatus.APPROVED);
        statuses.add(ChildStatus.REJECTED);
        statuses.add(ChildStatus.NOT_ENROLLED);

        assertEquals(4, statuses.size());
    }
}