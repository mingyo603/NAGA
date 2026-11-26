package com.example.naga;

import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.model.Child;

import org.junit.Test;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 아이 등록 입력값 검사 (ChildRepository.validateNewChild).
 * 서버 registerChild와 같은 기준인지 확인한다: 이름 1~100자, 생년월일 yyyy-MM-dd,
 * 성별 M/F 또는 null, 관계 1~50자.
 */
public class ChildRegistrationValidationTest {

    private Child child(String name, String birthDate, String gender) {
        Child child = new Child();
        child.name = name;
        child.birth_date = birthDate;
        child.gender = gender;
        return child;
    }

    @Test
    public void validChild_passes() {
        ChildRepository.validateNewChild(child("하늘", "2021-03-04", "F"), "Mother");
    }

    @Test
    public void nullGender_passes() {
        ChildRepository.validateNewChild(child("하늘", "2021-03-04", null), "Mother");
    }

    @Test
    public void nullChild_fails() {
        assertThrows(IllegalArgumentException.class,
                () -> ChildRepository.validateNewChild(null, "Mother"));
    }

    @Test
    public void blankName_fails() {
        assertThrows(IllegalArgumentException.class,
                () -> ChildRepository.validateNewChild(child("  ", "2021-03-04", "F"), "Mother"));
    }

    @Test
    public void tooLongName_fails() {
        String name = new String(new char[101]).replace('\0', '가');
        assertThrows(IllegalArgumentException.class,
                () -> ChildRepository.validateNewChild(child(name, "2021-03-04", "F"), "Mother"));
    }

    @Test
    public void wrongBirthDateFormat_fails() {
        assertThrows(IllegalArgumentException.class,
                () -> ChildRepository.validateNewChild(child("하늘", "2021.03.04", "F"), "Mother"));
    }

    @Test
    public void wrongGender_fails() {
        assertThrows(IllegalArgumentException.class,
                () -> ChildRepository.validateNewChild(child("하늘", "2021-03-04", "FEMALE"), "Mother"));
    }

    @Test
    public void blankRelation_fails() {
        assertThrows(IllegalArgumentException.class,
                () -> ChildRepository.validateNewChild(child("하늘", "2021-03-04", "F"), " "));
    }

    // 요청 ID는 서버 형식([A-Za-z0-9_-]{1,64})에 맞고, 매번 달라야 한다
    @Test
    public void requestIds_matchServerFormat_andAreUnique() {
        String first = ChildRepository.newRequestId();
        String second = ChildRepository.newRequestId();

        assertTrue(first.matches("[A-Za-z0-9_-]{1,64}"));
        assertTrue(ChildRepository.SIGNUP_REQUEST_ID.matches("[A-Za-z0-9_-]{1,64}"));
        assertNotEquals(first, second);
    }
}