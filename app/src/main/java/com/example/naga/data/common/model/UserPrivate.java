package com.example.naga.data.common.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.GeoPoint;

import java.util.Map;

public class UserPrivate {

    public String phone;
    public String email;
    public Map<String, Boolean> notification_settings;

    // 여러 주소 저장
    // { addressId: { nickname, road_address, detail, geo, is_primary } }
    public Map<String, Address> addresses;

    // { TERMS: {...}, PRIVACY: {...}, LOCATION: {...}, AGE_14: {...} }
    public Map<String, Consent> consents;

    public UserPrivate() {
    }

    public static class Address {

        // 주소 별칭: 집, 회사 등
        public String nickname;

        // 도로명 주소
        public String road_address;

        // 상세 주소 (null 가능)
        public String detail;

        // 주소 좌표
        public GeoPoint geo;

        // 대표 주소 여부
        public boolean is_primary;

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
