package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;

import java.util.Map;

public class UserPrivate {

    public String phone;
    public String email;
    public Map<String, Boolean> notification_settings;
    public Address address;                // { road_address, detail }
    public Map<String, Consent> consents;  // { TERMS: {...}, PRIVACY: {...}, LOCATION: {...}, AGE_14: {...} }

    public UserPrivate() {
    }

    public static class Address {
        public String road_address;
        public String detail;              // null 가능

        public Address() {
        }
    }

    public static class Consent {
        public boolean agreed;
        public Timestamp responded_at;
        public String terms_version;

        public Consent() {
        }
    }
}