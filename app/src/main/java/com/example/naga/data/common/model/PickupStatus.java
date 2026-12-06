package com.example.naga.data.common.model;

public final class PickupStatus {

    // daily_pickups.status
    public static final int WAITING = 10;
    public static final int MOVING = 20;
    public static final int HANDED_OVER = 30;
    public static final int ARRIVED_HOME = 40;
    public static final int ABSENT = 90;

    // daily_pickups.request_status (null = 요청 없음)
    public static final int REQUEST_PENDING = 10;
    public static final int REQUEST_ACCEPTED = 20;
    public static final int REQUEST_CANCELED = 80;
    public static final int REQUEST_EXPIRED = 90;

    // targets.response
    public static final int RESPONSE_WAITING = 0;
    public static final int RESPONSE_ACCEPTED = 1;
    public static final int RESPONSE_REJECTED = 2;
    public static final int RESPONSE_EXPIRED = 3;

    private PickupStatus() {
    }
}