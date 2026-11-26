package com.example.naga;

import static com.example.naga.PartCTestUtils.await;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.common.model.TravelMode;
import com.example.naga.data.location.Route;
import com.example.naga.data.location.TmapClient;
import com.google.firebase.firestore.GeoPoint;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Tmap 응답 해석 + (키가 있으면) 실제 호출 */
@RunWith(AndroidJUnit4.class)
public class TmapClientInstrumentedTest {

    // 서울시청 → 덕수궁 근처 (도보 몇 분 거리)
    private static final GeoPoint FROM = new GeoPoint(37.5665, 126.9780);
    private static final GeoPoint TO = new GeoPoint(37.5658, 126.9752);

    @Test
    public void parse_readsTotalsAndPath() throws Exception {
        String json = "{\"type\":\"FeatureCollection\",\"features\":["
                + "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[126.9780,37.5665]},"
                + "\"properties\":{\"totalDistance\":632,\"totalTime\":513}},"
                + "{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":"
                + "[[126.9780,37.5665],[126.9770,37.5662]]},\"properties\":{}},"
                + "{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":"
                + "[[126.9770,37.5662],[126.9752,37.5658]]},\"properties\":{}}]}";

        Route r = TmapClient.parse(json);

        assertEquals(513, r.total_time_sec);
        assertEquals(632, r.total_distance_m);
        assertEquals(9, r.etaMinutes());                       // 513초 → 9분 (올림)
        assertEquals("이어지는 점은 한 번만", 3, r.path.size());
        assertEquals(new GeoPoint(37.5665, 126.9780), r.path.get(0));   // [경도, 위도] → GeoPoint(위도, 경도)
        assertEquals(new GeoPoint(37.5658, 126.9752), r.path.get(2));
    }

    /** local.properties에 TMAP_APP_KEY가 있을 때만 실제로 Tmap을 부른다 */
    @Test
    public void realCall_walkAndCar() throws Exception {
        assumeFalse("TMAP_APP_KEY 없음 → 건너뜀", BuildConfig.TMAP_APP_KEY.isEmpty());
        TmapClient tmap = new TmapClient(BuildConfig.TMAP_APP_KEY);

        Route walk = await(tmap.findRoute(FROM, TO, TravelMode.WALK));
        assertTrue("도보 시간 > 0", walk.total_time_sec > 0);
        assertTrue("도보 거리 > 0", walk.total_distance_m > 0);
        assertTrue("경로 좌표가 있어야 함", walk.path.size() >= 2);

        Route car = await(tmap.findRoute(FROM, TO, TravelMode.CAR));
        assertTrue("차량 시간 > 0", car.total_time_sec > 0);
    }
}
