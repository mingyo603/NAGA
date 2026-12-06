package com.example.naga;

import com.example.naga.data.auth.AuthRepository;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

public class PhoneNumberBoundaryTest {

    @Test
    public void phoneWithSpacesAndParentheses_isNormalized() {
        assertEquals("01012345678",
                AuthRepository.normalizePhoneForStorage(" 010 (1234) 5678 "));
    }

    @Test
    public void nullPhone_isRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> AuthRepository.toFirebasePhoneNumber(null));
    }

    @Test
    public void whitespacePhone_isRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> AuthRepository.normalizePhoneForStorage("   "));
    }

    @Test
    public void koreanPhoneWithExtraDigit_isRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> AuthRepository.toFirebasePhoneNumber("010123456789"));
    }

    @Test
    public void koreanInternationalPhoneWithLeadingZero_isRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> AuthRepository.toFirebasePhoneNumber("+8201012345678"));
    }

    @Test
    public void internationalPhoneAtMaximumLength_isAccepted() {
        assertEquals("+123456789012345",
                AuthRepository.toFirebasePhoneNumber("+123456789012345"));
    }

    @Test
    public void internationalPhoneAboveMaximumLength_isRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> AuthRepository.toFirebasePhoneNumber("+1234567890123456"));
    }

    @Test
    public void invalidNumbersNeverMatch() {
        assertFalse(AuthRepository.isSamePhoneNumber("invalid", "invalid"));
        assertFalse(AuthRepository.isSamePhoneNumber(null, null));
        assertFalse(AuthRepository.isSamePhoneNumber("01012345678", null));
    }
}
