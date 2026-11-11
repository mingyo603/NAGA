package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

public class ChildPhoto {

    @DocumentId
    public String photo_id;

    public String image_ref;
    @ServerTimestamp
    public Timestamp registered_at;

    public ChildPhoto() {
    }
}
