package com.example.naga.data.common.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.GeoPoint;

public class User {

    @DocumentId
    public String user_id;

    public String role;
    public String name;
    public String kg_id;
    public boolean accepts_requests;
    public GeoPoint home_geo;
    public String profile_img;
    public Boolean hof_public;      // 명예의 전당 공개 여부. null이면 공개로 봄 (설정 화면에서 끄면 false)

    public User() {
    }
}
