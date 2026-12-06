package com.example.naga;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.user.AddressSearchRepository;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.GeoPoint;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class AddressSearchInstrumentedTest {

    @Test
    public void parseRoadAddressAndCoordinates_works() throws Exception {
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
        AddressSearchRepository.AddressResult result = results.get(0);
        assertEquals("서울특별시 영등포구 당산로 214", result.roadAddress);
        assertEquals(new GeoPoint(37.532775, 126.901322), result.geo);
    }

    @Test
    public void parseEmptyResults_returnsEmptyList() throws Exception {
        String json = "{\"coordinateInfo\":{\"coordinate\":[]}}";
        List<AddressSearchRepository.AddressResult> results =
                AddressSearchRepository.parse(json);
        assertTrue(results.isEmpty());
    }

    @Test
    public void searchWithoutApiKey_isRejected() throws Exception {
        AddressSearchRepository repository = new AddressSearchRepository("");
        try {
            Tasks.await(repository.searchAddresses(
                    "서울특별시 영등포구 당산로 214"), 10, TimeUnit.SECONDS);
            fail("API 키가 없으면 검색이 실패해야 합니다.");
        } catch (ExecutionException expected) {
            assertTrue(expected.getCause() instanceof IllegalStateException);
        }
    }

    @Test
    public void searchWithEmptyAddress_isRejected() throws Exception {
        AddressSearchRepository repository = new AddressSearchRepository("test-key");
        try {
            Tasks.await(repository.searchAddresses(" "), 10, TimeUnit.SECONDS);
            fail("빈 주소는 검색할 수 없어야 합니다.");
        } catch (ExecutionException expected) {
            assertTrue(expected.getCause() instanceof IllegalArgumentException);
        }
    }

    @Test(timeout = 30000)
    public void httpErrorBody_isIncludedAndKeyRedacted() throws Exception {
        // 외부 Tmap에 의존하지 않고 실제 HTTP 오류 스트림을 확인한다.
        try (ServerSocket server = new ServerSocket(0)) {
            server.setSoTimeout(15000);
            Thread responder = new Thread(() -> {
                try (Socket socket = server.accept()) {
                    socket.setSoTimeout(10000);
                    // 요청 헤더 끝까지 읽고 응답한다.
                    java.io.BufferedReader reader = new java.io.BufferedReader(
                            new java.io.InputStreamReader(
                                    socket.getInputStream(), StandardCharsets.UTF_8));
                    String line;
                    while ((line = reader.readLine()) != null && !line.isEmpty()) {
                        // Consume request headers
                    }
                    String body = "{\"error\":\"invalid key test-secret-key\"}";
                    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                    String response = "HTTP/1.1 403 Forbidden\r\n"
                            + "Content-Type: application/json; charset=utf-8\r\n"
                            + "Content-Length: " + bytes.length + "\r\n"
                            + "Connection: close\r\n\r\n";
                    OutputStream output = socket.getOutputStream();
                    output.write(response.getBytes(StandardCharsets.UTF_8));
                    output.write(bytes);
                    output.flush();
                } catch (Exception ignored) {
                    // 테스트 실패는 클라이언트의 timeout 또는 assertion으로 드러난다.
                }
            });
            responder.start();
            AddressSearchRepository repository = new AddressSearchRepository(
                    "test-secret-key", "http://127.0.0.1:" + server.getLocalPort() + "/tmap");
            try {
                Tasks.await(repository.searchAddresses("테스트 주소"),
                        15, TimeUnit.SECONDS);
                fail("HTTP 403 오류는 실패해야 합니다.");
            } catch (ExecutionException expected) {
                String message = expected.getCause().getMessage();
                assertNotNull(message);
                assertTrue(message, message.contains("HTTP 403"));
                assertTrue(message, message.contains("invalid key"));
                assertTrue(message, message.contains("[REDACTED]"));
                assertFalse(message, message.contains("test-secret-key"));
            } finally {
                responder.join(2000);
            }
        }
    }

    @Test(timeout = 60000)
    public void liveTmapAddressSearch_works() throws Exception {
        String appKey = BuildConfig.TMAP_APP_KEY;
        if (appKey == null || appKey.trim().isEmpty()) {
            org.junit.Assume.assumeTrue(
                    "Tmap API 키가 없어 실제 요청을 건너뜁니다.", false);
        }
        AddressSearchRepository repository = new AddressSearchRepository(appKey);
        List<AddressSearchRepository.AddressResult> results = Tasks.await(
                repository.searchAddresses("서울특별시 영등포구 당산로 214"),
                30, TimeUnit.SECONDS);
        assertFalse("Tmap에서 주소 검색 결과가 반환되어야 합니다.",
                results.isEmpty());
        AddressSearchRepository.AddressResult first = results.get(0);
        assertNotNull(first.roadAddress);
        assertFalse(first.roadAddress.isEmpty());
        assertNotNull(first.geo);
    }
}