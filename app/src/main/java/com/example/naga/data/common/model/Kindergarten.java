package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.GeoPoint;

public class Kindergarten {

    @DocumentId
    public String kg_id;

    public String name;
    public String address;
    public GeoPoint location;
    public String invite_code;
    public Timestamp invite_code_expires_at;

    public Kindergarten() {
    }
}
