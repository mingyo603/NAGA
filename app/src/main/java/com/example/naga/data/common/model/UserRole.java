package com.example.naga.data.common.model;

/** users.role 값. Firestore에는 이름 문자열("PARENT")로 저장한다. 예: user.role = UserRole.PARENT.name(); */
public enum UserRole {
    PARENT,   // 보호자
    TEACHER   // 교사
}