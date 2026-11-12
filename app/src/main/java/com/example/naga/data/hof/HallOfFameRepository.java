package com.example.naga.data.hof;

import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.HelperStat;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.repository.DataListener;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.FieldPath;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 명예의 전당 랭킹 조회 (파트 C).
 * 경로: kindergartens/{kgId}/helper_stats
 */
public class HallOfFameRepository {

    private static final int WHERE_IN_MAX = 30;   // Firestore whereIn 한 번에 최대 30개

    private final FirebaseFirestore db;

    public HallOfFameRepository(FirebaseFirestore db) {
        this.db = db;
    }

    /**
     * 한 달 랭킹을 점수 높은 순으로 실시간 구독한다.
     * (복합 인덱스: year_month + score desc)
     *
     * @param yearMonth "2026-11". 이번 달은 HofDates.thisYearMonth()
     */
    public ListenerRegistration listenRanking(String kgId, String yearMonth, int limit,
                                              DataListener<List<HelperStat>> listener) {
        return FirestorePaths.helperStats(db, kgId)
                .whereEqualTo("year_month", yearMonth)
                .orderBy("score", Query.Direction.DESCENDING)
                .limit(limit)
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    List<HelperStat> list = new ArrayList<>();
                    if (snap != null) {
                        for (QueryDocumentSnapshot doc : snap) {
                            list.add(doc.toObject(HelperStat.class));
                        }
                    }
                    listener.onChanged(list);
                });
    }

    /** 랭킹에 이름·사진을 붙이기 위해 users 문서를 한 번에 읽는다. 결과: { uid: User } */
    public Task<Map<String, User>> loadUsers(List<String> uids) {
        List<Task<QuerySnapshot>> tasks = new ArrayList<>();
        for (int i = 0; i < uids.size(); i += WHERE_IN_MAX) {
            List<String> chunk = uids.subList(i, Math.min(i + WHERE_IN_MAX, uids.size()));
            tasks.add(db.collection(FirestorePaths.USERS)
                    .whereIn(FieldPath.documentId(), new ArrayList<>(chunk))
                    .get());
        }
        return Tasks.whenAll(tasks).continueWith(t -> {
            Map<String, User> users = new HashMap<>();
            for (Task<QuerySnapshot> q : tasks) {
                if (!q.isSuccessful() || q.getResult() == null) continue;
                for (QueryDocumentSnapshot doc : q.getResult()) {
                    User u = doc.toObject(User.class);
                    if (u != null) users.put(doc.getId(), u);
                }
            }
            return users;
        });
    }
}
