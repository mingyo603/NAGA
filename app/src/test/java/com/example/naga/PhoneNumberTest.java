package com.example.naga;

import com.example.naga.data.auth.AuthRepository;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class PhoneNumberTest {

    // 국내 휴대폰 번호를 Firebase 국제번호 형식으로 변환
    @Test
    public void koreanPhone_convertsToFirebaseFormat() {
        assertEquals(
                "+821012345678",
                AuthRepository.toFirebasePhoneNumber("01012345678")
        );
    }

    // 하이픈이 포함된 국내 휴대폰 번호 변환
    @Test
    public void koreanPhoneWithHyphens_convertsToFirebaseFormat() {
        assertEquals(
                "+821012345678",
                AuthRepository.toFirebasePhoneNumber("010-1234-5678")
        );
    }

    // 이미 국제번호 형식인 한국 번호는 그대로 사용
    @Test
    public void internationalKoreanPhone_keepsFirebaseFormat() {
        assertEquals(
                "+821012345678",
                AuthRepository.toFirebasePhoneNumber("+821012345678")
        );
    }

    // 국가번호가 포함된 숫자 형식도 국제번호로 변환
    @Test
    public void koreanCountryCode_convertsToFirebaseFormat() {
        assertEquals(
                "+821012345678",
                AuthRepository.toFirebasePhoneNumber("821012345678")
        );
    }

    // 한국 국제번호를 Firestore 저장 형식으로 변환
    @Test
    public void koreanPhone_normalizesForStorage() {
        assertEquals(
                "01012345678",
                AuthRepository.normalizePhoneForStorage("+821012345678")
        );
    }

    // 하이픈이 포함된 번호도 숫자만 저장
    @Test
    public void koreanPhoneWithHyphens_normalizesForStorage() {
        assertEquals(
                "01012345678",
                AuthRepository.normalizePhoneForStorage("010-1234-5678")
        );
    }

    // 국내번호와 국제번호가 같은 번호인지 확인
    @Test
    public void koreanAndInternationalPhones_areEqual() {
        assertTrue(
                AuthRepository.isSamePhoneNumber(
                        "01012345678",
                        "+821012345678"
                )
        );
    }

    // 하이픈이 포함된 번호와 국제번호 비교
    @Test
    public void hyphenatedAndInternationalPhones_areEqual() {
        assertTrue(
                AuthRepository.isSamePhoneNumber(
                        "010-1234-5678",
                        "+821012345678"
                )
        );
    }

    // 서로 다른 전화번호는 일치하지 않아야 함
    @Test
    public void differentPhones_areNotEqual() {
        assertFalse(
                AuthRepository.isSamePhoneNumber(
                        "01012345678",
                        "+821087654321"
                )
        );
    }

    // Firebase 미국 테스트 전화번호 유지
    @Test
    public void usTestPhone_keepsInternationalFormat() {
        assertEquals(
                "+16505553434",
                AuthRepository.toFirebasePhoneNumber("+16505553434")
        );
    }

    // 미국 테스트 번호의 Firestore 저장 형식
    @Test
    public void usTestPhone_normalizesForStorage() {
        assertEquals(
                "16505553434",
                AuthRepository.normalizePhoneForStorage("+16505553434")
        );
    }

    // 미국 국제번호와 숫자만 있는 번호 비교
    @Test
    public void usTestPhone_withAndWithoutPlus_areEqual() {
        assertTrue(
                AuthRepository.isSamePhoneNumber(
                        "+16505553434",
                        "16505553434"
                )
        );
    }

    // 길이가 잘못된 국내번호는 거부
    @Test
    public void invalidKoreanPhone_isRejected() {
        assertInvalidPhone("0101234567");
    }

    // 전화번호가 비어 있으면 거부
    @Test
    public void emptyPhone_isRejected() {
        assertInvalidPhone("");
    }

    // 전화번호에 문자가 포함되면 거부
    @Test
    public void phoneWithLetters_isRejected() {
        assertInvalidPhone("010ABCD5678");
    }

    // 잘못된 전화번호 형식에 대한 공통 검증
    private void assertInvalidPhone(String phoneNumber) {
        try {
            AuthRepository.toFirebasePhoneNumber(phoneNumber);
            fail("잘못된 전화번호가 허용되었습니다.");

        } catch (IllegalArgumentException expected) {
            // 잘못된 형식이 거부되면 정상
        }
    }
}
