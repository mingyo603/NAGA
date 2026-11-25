package com.example.naga.data.hof;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.repository.HelperStatsRecorder;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * HelperStatsRecorder 구현 (파트 C).
 * 파트 B는 도우미가 맡은 하원 건이 귀가 완료됐을 때만 호출한다:
 *   new FirestoreHelperStatsRecorder(db).recordHelp(pickup.kg_id, helperUid);
 */
public class FirestoreHelperStatsRecorder implements HelperStatsRecorder {

    /** 도움 1번당 점수. 점수 규칙이 바뀌면 여기만 고친다 */
    public static final int SCORE_PER_HELP = 1;

    private final FirebaseFirestore db;

    public FirestoreHelperStatsRecorder(FirebaseFirestore db) {
        this.db = db;
    }

    @Override
    public Task<Void> recordHelp(String kgId, String helperUid) {
        Date now = new Date();
        String docId = FirestorePaths.helperStatId(HofDates.compactMonth(now), helperUid);

        // 문서가 없으면 만들고, 있으면 숫자만 올린다 (increment는 없는 필드를 0으로 보고 더함)
        Map<String, Object> data = new HashMap<>();
        data.put("user_id", helperUid);
        data.put("year_month", HofDates.yearMonth(now));
        data.put("help_count", FieldValue.increment(1));
        data.put("score", FieldValue.increment(SCORE_PER_HELP));

        return FirestorePaths.helperStats(db, kgId).document(docId).set(data, SetOptions.merge());
    }
}
