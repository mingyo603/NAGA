package com.example.naga.data.location;

import com.example.naga.data.common.model.TravelMode;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.GeoPoint;

/**
 * 두 지점 사이 경로·소요시간을 구하는 "약속".
 * 실제 구현은 TmapClient. 테스트에서는 가짜 구현을 넣어 Tmap을 부르지 않는다.
 */
public interface RouteFinder {

    /**
     * @param from 출발 좌표
     * @param to   도착 좌표
     * @param mode WALK = 도보, CAR = 자동차
     */
    Task<Route> findRoute(GeoPoint from, GeoPoint to, TravelMode mode);
}
