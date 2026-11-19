package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.GeoPoint;

import java.util.List;

public class LiveLocation {

    @DocumentId
    public String user_id;          // 문서 ID = 데려가는 사람 UID, 필드로는 저장 안 됨

    public GeoPoint geo;
    public Integer eta_min;         // Tmap 연동 전에는 null
    public Integer remaining_m;
    public String travel_mode;      // TravelMode 이름 ("WALK" / "CAR")
    public Timestamp departed_at;
    public Timestamp updated_at;
    public List<String> viewer_ids; // 위치를 볼 수 있는 사람: 데려가는 아이들의 보호자 + 담당 교사

    public LiveLocation() {
    }
}