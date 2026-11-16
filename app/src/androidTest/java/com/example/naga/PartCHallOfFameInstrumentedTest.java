package com.example.naga;

import static com.example.naga.PartCTestUtils.assertServerQueryWorks;
import static com.example.naga.PartCTestUtils.await;
import static com.example.naga.PartCTestUtils.deleteAll;
import static com.example.naga.PartCTestUtils.testId;
import static com.example.naga.PartCTestUtils.waitUntil;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.HelperStat;
import com.example.naga.data.common.model.User;
import com.example.naga.data.hof.FirestoreHelperStatsRecorder;
import com.example.naga.data.hof.HallOfFameRepository;
import com.example.naga.data.hof.HofDates;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 파트 C 명예의 전당 통합 테스트 (실제 Firestore 사용).
 * listenRanking은 복합 인덱스(year_month + score desc)가 필요하다.
 */
@RunWith(AndroidJUnit4.class)
public class PartCHallOfFameInstrumentedTest {

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirestoreHelperStatsRecorder recorder = new FirestoreHelperStatsRecorder(db);
    private final HallOfFameRepository repo = new HallOfFameRepository(db);

    private final String kgId = testId("kg");
    private final String helperA = testId("helper_a");
    private final String helperB = testId("helper_b");

    @After
    public void cleanUp() throws Exception {
        deleteAll(db, FirestorePaths.helperStats(db, kgId));
        await(db.collection(FirestorePaths.USERS).document(helperA).delete());
        await(db.collection(FirestorePaths.USERS).document(helperB).delete());
    }

    @Test(timeout = 60000)
    public void recordHelp_createsThenIncrements() throws Exception {
        await(recorder.recordHelp(kgId, helperA));
        await(recorder.recordHelp(kgId, helperA));

        String docId = FirestorePaths.helperStatId(HofDates.compactMonth(new Date()), helperA);
        DocumentSnapshot doc = await(FirestorePaths.helperStats(db, kgId).document(docId).get());

        assertTrue("문서가 없으면 새로 만들어야 해요", doc.exists());
        assertEquals(helperA, doc.getString("user_id"));
        assertEquals(HofDates.thisYearMonth(), doc.getString("year_month"));
        assertEquals(Long.valueOf(2), doc.getLong("help_count"));
        assertEquals(Long.valueOf(2L * FirestoreHelperStatsRecorder.SCORE_PER_HELP), doc.getLong("score"));
    }

    @Test(timeout = 120000)
    public void ranking_highScoreFirst_andLoadUsers() throws Exception {
        for (int i = 0; i < 3; i++) await(recorder.recordHelp(kgId, helperA));
        await(recorder.recordHelp(kgId, helperB));

        List<HelperStat> ranking = waitUntil(
                l -> repo.listenRanking(kgId, HofDates.thisYearMonth(), 10, l),
                v -> v.size() == 2, 20);

        assertEquals(helperA, ranking.get(0).user_id);
        assertEquals(3, ranking.get(0).help_count);
        assertEquals(helperB, ranking.get(1).user_id);

        // 서버에서도 같은 쿼리가 되는지 (인덱스 확인)
        assertEquals(2, assertServerQueryWorks(FirestorePaths.helperStats(db, kgId)
                .whereEqualTo("year_month", HofDates.thisYearMonth())
                .orderBy("score", Query.Direction.DESCENDING)).size());

        // 랭킹에 붙일 이름
        await(db.collection(FirestorePaths.USERS).document(helperA).set(userData("지우 엄마")));
        await(db.collection(FirestorePaths.USERS).document(helperB).set(userData("서준 아빠")));

        Map<String, User> users = await(repo.loadUsers(Arrays.asList(helperA, helperB)));
        assertEquals("지우 엄마", users.get(helperA).name);
        assertEquals("서준 아빠", users.get(helperB).name);
    }

    @Test(timeout = 60000)
    public void ranking_otherMonthIsEmpty() throws Exception {
        await(recorder.recordHelp(kgId, helperA));

        List<HelperStat> ranking = waitUntil(
                l -> repo.listenRanking(kgId, "1999-01", 10, l),
                v -> true, 20);
        assertTrue("다른 달 랭킹에는 나오면 안 돼요", ranking.isEmpty());
    }

    private static Map<String, Object> userData(String name) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("role", "PARENT");
        return m;
    }
}