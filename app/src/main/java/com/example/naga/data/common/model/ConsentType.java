package com.example.naga.data.common.model;

/** users/{uid}/private/info 의 consents map 키. 예: consents.put(ConsentType.TERMS.name(), consent); */
public enum ConsentType {
    TERMS,     // 서비스 이용약관
    PRIVACY,   // 개인정보 수집·이용
    LOCATION,  // 위치정보 이용
    AGE_14     // 만 14세 이상 확인
}