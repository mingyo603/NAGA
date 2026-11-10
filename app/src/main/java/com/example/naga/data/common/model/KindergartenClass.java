package com.example.naga.data.common.model;

import com.google.firebase.firestore.DocumentId;

public class KindergartenClass {

    @DocumentId
    public String class_id;

    public String kg_id;
    public String name;
    public String teacher_id;

    public KindergartenClass() {
    }
}
