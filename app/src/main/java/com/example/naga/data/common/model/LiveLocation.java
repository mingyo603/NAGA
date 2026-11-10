package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.GeoPoint;

public class LiveLocation {

    @DocumentId
    public String user_id;              // 문서 ID = uid

    public GeoPoint geo;
    public Integer eta_min;             // 티맵 응답 전 null
    public Integer remaining_m;
    public String travel_mode;          // WALK / CAR
    public Timestamp departed_at;
    public Timestamp updated_at;

    public LiveLocation() {
    }
}