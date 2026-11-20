package com.example.naga.data.location;

import com.google.firebase.firestore.GeoPoint;

import java.util.Collections;
import java.util.List;

/** 경로 조회 결과 (Tmap 응답을 정리한 값) */
public class Route {

    public final int total_time_sec;     // 예상 소요시간 (초)
    public final int total_distance_m;   // 남은 거리 (m)
    public final List<GeoPoint> path;    // 지도에 그릴 경로 좌표 (출발 → 도착 순서)

    public Route(int totalTimeSec, int totalDistanceM, List<GeoPoint> path) {
        this.total_time_sec = totalTimeSec;
        this.total_distance_m = totalDistanceM;
        this.path = path != null ? Collections.unmodifiableList(path) : Collections.<GeoPoint>emptyList();
    }

    /** 예상 소요시간 (분, 올림). 1분 미만이면 1분으로 표시 */
    public int etaMinutes() {
        if (total_time_sec <= 0) return 0;
        return (int) Math.ceil(total_time_sec / 60.0);
    }
}
