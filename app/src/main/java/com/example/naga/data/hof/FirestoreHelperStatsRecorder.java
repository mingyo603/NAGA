package com.example.naga.data.hof;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.HelperStat;
import com.example.naga.data.common.repository.HelperStatsRecorder;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * HelperStatsRecorder 구현 (파트 C).
 * 파트 B는 도우미가 맡은 하원 건이 귀가 완료됐을 때만 호출한다:
 *   new FirestoreHelperStatsRecorder(db).recordHelp(pickup.kg_id, helperUid, pickup.pickup_id);
 */
public class FirestoreHelperStatsRecorder implements HelperStatsRecorder {

    /** 도움 1번당 점수. 점수 규칙이 바뀌면 여기만 고친다 */
    public static final int SCORE_PER_HELP = 1;

    private final FirebaseFirestore db;

    public FirestoreHelperStatsRecorder(FirebaseFirestore db) {
        this.db = db;
    }

    @Override
    public Task<Void> recordHelp(String kgId, String helperUid, String pickupId) {
        if (isBlank(kgId) || isBlank(helperUid) || isBlank(pickupId)) {
            return Tasks.forException(new IllegalArgumentException("kgId, helperUid, pickupId는 비울 수 없어요"));
        }
        Date now = new Date();
        DocumentReference ref = FirestorePaths.helperStats(db, kgId)
                .document(FirestorePaths.helperStatId(HofDates.compactMonth(now), helperUid));

        // 트랜잭션: 이미 반영한 하원 건이면 아무것도 안 함 (동시에 두 번 호출돼도 한 번만 반영)
        return db.runTransaction(tx -> {
            DocumentSnapshot snap = tx.get(ref);
            if (snap.exists()) {
                HelperStat stat = snap.toObject(HelperStat.class);
                if (stat != null && stat.pickup_ids != null && stat.pickup_ids.contains(pickupId)) {
                    return null;
                }
            }
            Map<String, Object> data = new HashMap<>();
            data.put("user_id", helperUid);
            data.put("year_month", HofDates.yearMonth(now));
            data.put("help_count", FieldValue.increment(1));
            data.put("score", FieldValue.increment(SCORE_PER_HELP));
            data.put("pickup_ids", FieldValue.arrayUnion(pickupId));
            tx.set(ref, data, SetOptions.merge());
            return null;
        });
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
