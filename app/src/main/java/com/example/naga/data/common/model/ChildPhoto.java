package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;

public class ChildPhoto {

    @DocumentId
    public String photo_id;

    public String child_id;
    public String image_ref;
    public Timestamp registered_at;

    public ChildPhoto() {
    }
}
