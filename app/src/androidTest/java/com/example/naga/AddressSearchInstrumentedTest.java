package com.example.naga;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.user.AddressSearchRepository;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.GeoPoint;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class AddressSearchInstrumentedTest {

    @Test
    public void parseRoadAddressAndCoordinates_works()
            throws Exception {

        String json = "{"
                + "\"coordinateInfo\":{"
                + "\"coordType\":\"WGS84GEO\","
                + "\"addressFlag\":\"F02\","
                + "\"totalCount\":\"1\","
                + "\"coordinate\":[{"
                + "\"city_do\":\"서울특별시\","
                + "\"gu_gun\":\"영등포구\","
                + "\"eup_myun\":\"\","
                + "\"newRoadName\":\"당산로\","
                + "\"newBuildingIndex\":\"214\","
                + "\"newLat\":\"37.532201\","
                + "\"newLon\":\"126.902556\","
                + "\"newLatEntr\":\"37.532775\","
                + "\"newLonEntr\":\"126.901322\""
                + "}]"
                + "}"
                + "}";

        List<AddressSearchRepository.AddressResult> results =
                AddressSearchRepository.parse(json);

        assertEquals(1, results.size());

        AddressSearchRepository.AddressResult result =
                results.get(0);

        assertEquals(
                "서울특별시 영등포구 당산로 214",
                result.roadAddress
        );

        assertEquals(
                new GeoPoint(37.532775, 126.901322),
                result.geo
        );
    }

    @Test
    public void parseEmptyResults_returnsEmptyList()
            throws Exception {

        String json =
                "{\"coordinateInfo\":{\"coordinate\":[]}}";

        List<AddressSearchRepository.AddressResult> results =
                AddressSearchRepository.parse(json);

        assertTrue(results.isEmpty());
    }

    @Test
    public void searchWithoutApiKey_isRejected()
            throws Exception {

        AddressSearchRepository repository =
                new AddressSearchRepository("");

        try {
            Tasks.await(
                    repository.searchAddresses(
                            "서울특별시 영등포구 당산로 214"
                    ),
                    10,
                    TimeUnit.SECONDS
            );

            fail("API 키가 없으면 검색이 실패해야 합니다.");

        } catch (ExecutionException expected) {

            assertTrue(
                    expected.getCause()
                            instanceof IllegalStateException
            );
        }
    }

    @Test
    public void searchWithEmptyAddress_isRejected()
            throws Exception {

        AddressSearchRepository repository =
                new AddressSearchRepository("test-key");

        try {
            Tasks.await(
                    repository.searchAddresses(" "),
                    10,
                    TimeUnit.SECONDS
            );

            fail("빈 주소는 검색할 수 없어야 합니다.");

        } catch (ExecutionException expected) {

            assertTrue(
                    expected.getCause()
                            instanceof IllegalArgumentException
            );
        }
    }

    @Test(timeout = 60000)
    public void liveTmapAddressSearch_works()
            throws Exception {

        String appKey = BuildConfig.TMAP_APP_KEY;

        if (appKey == null || appKey.trim().isEmpty()) {
            org.junit.Assume.assumeTrue(
                    "Tmap API 키가 없어 실제 요청을 건너뜁니다.",
                    false
            );
        }

        AddressSearchRepository repository =
                new AddressSearchRepository(appKey);

        List<AddressSearchRepository.AddressResult> results =
                Tasks.await(
                        repository.searchAddresses(
                                "서울특별시 영등포구 당산로 214"
                        ),
                        30,
                        TimeUnit.SECONDS
                );

        assertFalse(
                "Tmap에서 주소 검색 결과가 반환되어야 합니다.",
                results.isEmpty()
        );

        AddressSearchRepository.AddressResult first =
                results.get(0);

        assertNotNull(first.roadAddress);
        assertFalse(first.roadAddress.isEmpty());
        assertNotNull(first.geo);
    }
}