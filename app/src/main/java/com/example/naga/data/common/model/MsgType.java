package com.example.naga.data.common.model;

/** 채팅 메시지 종류. Firestore에는 이름 문자열("TEXT")로 저장한다. */
public enum MsgType {
    TEXT,
    IMAGE,   // content = 압축한 base64 이미지 (무료 요금제라 Storage 미사용, 문서 1MB 제한)
    SYSTEM   // "하원 요청이 수락됐어요" 같은 안내 문구
}