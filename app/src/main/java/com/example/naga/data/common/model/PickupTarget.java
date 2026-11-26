package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;

public class PickupTarget {

    public String user_id;              // 문서 ID와 같은 값, 컬렉션 그룹 조회용으로 필드에도 저장
    public String pickup_date;
    public int distance_m;
    public Integer walk_min;
    public Integer drive_min;
    public int response;                // PickupStatus 참고
    public Timestamp responded_at;

    public String helper_pickup_id;     // 대상자가 그날 직접 데려가는 하원 ID (보안 규칙이 같은 반·같은 날짜 담당자인지 확인)

    public PickupTarget() {
    }
}