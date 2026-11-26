package com.example.naga;

import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.model.Child;

import org.junit.Test;

import static org.junit.Assert.assertThrows;

public class ChildRegistrationBoundaryTest {

    private Child child(String name, String birthDate, String gender) {
        Child child = new Child();
        child.name = name;
        child.birth_date = birthDate;
        child.gender = gender;
        return child;
    }

    @Test
    public void nameAtMinimumLength_passes() {
        ChildRepository.validateNewChild(child("김", "2021-03-04", "M"), "부");
    }

    @Test
    public void nameAtMaximumLength_passes() {
        ChildRepository.validateNewChild(child("가".repeat(100), "2021-03-04", "F"), "모");
    }

    @Test
    public void nullName_fails() {
        assertThrows(IllegalArgumentException.class,
                () -> ChildRepository.validateNewChild(child(null, "2021-03-04", "F"), "모"));
    }

    @Test
    public void nullBirthDate_fails() {
        assertThrows(IllegalArgumentException.class,
                () -> ChildRepository.validateNewChild(child("하늘", null, "F"), "모"));
    }

    @Test
    public void birthDateWithoutZeroPadding_fails() {
        assertThrows(IllegalArgumentException.class,
                () -> ChildRepository.validateNewChild(child("하늘", "2021-3-4", "F"), "모"));
    }

    @Test
    public void relationAtMaximumLength_passes() {
        ChildRepository.validateNewChild(child("하늘", "2021-03-04", "F"), "가".repeat(50));
    }

    @Test
    public void relationAboveMaximumLength_fails() {
        assertThrows(IllegalArgumentException.class,
                () -> ChildRepository.validateNewChild(child("하늘", "2021-03-04", "F"), "가".repeat(51)));
    }

    @Test
    public void nullRelation_fails() {
        assertThrows(IllegalArgumentException.class,
                () -> ChildRepository.validateNewChild(child("하늘", "2021-03-04", "F"), null));
    }

    @Test
    public void trimmedNameAndRelationAtMaximumLength_pass() {
        ChildRepository.validateNewChild(
                child(" " + "가".repeat(100) + " ", "2021-03-04", "F"),
                " " + "가".repeat(50) + " ");
    }
}
