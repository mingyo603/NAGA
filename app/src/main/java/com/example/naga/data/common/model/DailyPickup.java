package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.GeoPoint;

public class DailyPickup {

    @DocumentId
    public String pickup_id;            // 문서 ID = {childId}_{yyyyMMdd}, 필드로는 저장 안 됨

    public String child_id;
    public String kg_id;
    public String class_id;
    public String pickup_date;          // "2026-11-09"
    public Timestamp scheduled_time;
    public int status;                  // PickupStatus 참고
    public String guardian_id;          // 처음엔 주 보호자, 요청 수락 시 도우미
    public Integer request_status;      // null = 요청 없음
    public String request_message;
    public String requested_by;         // 하원 요청을 보낸 보호자 UID (요청 없으면 null)
    public String original_guardian_id; // 요청 수락 전 데려갈 사람. 수락 후 취소하면 이 사람으로 되돌림

    public Timestamp requested_at;      // 첫 요청 시각. 1시간 지나도 수락이 없으면 서버가 만료(90) 처리

    public GeoPoint dest_geo;           // 대리 하원 목적지. null 이면 요청한 보호자의 집 (요청할 때만 지정)
    public String dest_label;           // 목적지 이름 (화면 표시용, 예: "외할머니 댁"). null 가능
    public String teacher_id;
    public Timestamp handed_at;
    public Timestamp arrived_home_at;

    public DailyPickup() {
    }
}