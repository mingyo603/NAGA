package com.example.naga.data.common.model;

import com.google.firebase.firestore.DocumentId;

public class UserPrivate {

    @DocumentId
    public String user_id;

    public String phone;
    public String email;

    public UserPrivate() {
    }
}
