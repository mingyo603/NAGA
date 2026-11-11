package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.List;
import java.util.Map;

public class Child {

    @DocumentId
    public String child_id;

    public String kg_id;
    public String class_id;
    public String name;
    public String birth_date;
    public String gender;
    public String main_photo_id;
    public int status;
    public Timestamp decided_at;
    public String decided_by;
    @ServerTimestamp
    public Timestamp created_at;

    public Map<String, ChildGuardian> guardians;
    public List<String> guardian_ids;

    public Child() {
    }
}
