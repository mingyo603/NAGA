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
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 명예의 전당 랭킹 조회 (파트 C).
 * 경로: kindergartens/{kgId}/helper_stats
 */
public class HallOfFameRepository {

    /** 랭킹 한 줄 */
    public static class RankEntry {
        public int rank;          // 점수가 같으면 같은 순위 (1, 1, 3 …)
        public HelperStat stat;
        public User user;
    }

    private static final int WHERE_IN_MAX = 30;   // Firestore whereIn 한 번에 최대 30개
    private static final int FETCH_LIMIT = 100;   // 비공개·탈퇴 사용자를 빼고도 순위를 채우려고 넉넉히 읽음

    private final FirebaseFirestore db;

    public HallOfFameRepository(FirebaseFirestore db) {
        this.db = db;
    }

    /**
     * 한 달 랭킹을 실시간 구독한다. 이름·사진(User)을 붙이고, 공개를 끈 사람과 탈퇴한 사람은 뺀다.
     * 점수가 같으면 같은 순위이고, rankLimit 등수 안이면 동점자까지 모두 넘긴다.
     * 예: rankLimit = 3이고 3등이 두 명이면 4명이 넘어온다.
     * (복합 인덱스: year_month + score desc)
     *
     * @param yearMonth "2026-11". 이번 달은 HofDates.thisYearMonth()
     * @param rankLimit 몇 등까지 보여 줄지 (시상대는 3)
     */
    public ListenerRegistration listenRanking(String kgId, String yearMonth, int rankLimit,
                                              DataListener<List<RankEntry>> listener) {
        final AtomicInteger latest = new AtomicInteger();

        return FirestorePaths.helperStats(db, kgId)
                .whereEqualTo("year_month", yearMonth)
                .orderBy("score", Query.Direction.DESCENDING)
                .limit(FETCH_LIMIT)
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        listener.onError(e);
                        return;
                    }
                    List<HelperStat> stats = new ArrayList<>();
                    List<String> uids = new ArrayList<>();
                    if (snap != null) {
                        for (QueryDocumentSnapshot doc : snap) {
                            HelperStat s = doc.toObject(HelperStat.class);
                            stats.add(s);
                            uids.add(s.user_id);
                        }
                    }

                    final int version = latest.incrementAndGet();
                    loadUsers(uids).addOnCompleteListener(t -> {
                        if (version != latest.get()) return;   // 더 최신 랭킹이 이미 들어옴 → 이전 결과는 버림
                        if (!t.isSuccessful()) {
                            listener.onError(t.getException());
                            return;
                        }
                        listener.onChanged(buildRanking(stats, t.getResult(), rankLimit));
                    });
                });
    }

    /**
     * 순위 계산 (화면 연결 없이 테스트할 수 있게 분리).
     * 공개를 끈 사람(hof_public == false)과 users 문서가 없는 사람(탈퇴)은 빼고,
     * 점수가 같으면 같은 순위를 준다. rankLimit 등수 안에 드는 사람만 넘긴다.
     */
    public static List<RankEntry> buildRanking(List<HelperStat> stats, Map<String, User> users, int rankLimit) {
        List<HelperStat> sorted = new ArrayList<>(stats);
        sorted.sort((a, b) -> Integer.compare(b.score, a.score));

        List<RankEntry> result = new ArrayList<>();
        int position = 0;
        int rank = 0;
        Integer prevScore = null;

        for (HelperStat s : sorted) {
            User u = users.get(s.user_id);
            if (u == null || Boolean.FALSE.equals(u.hof_public)) continue;

            position++;
            if (prevScore == null || s.score != prevScore) {
                rank = position;
                prevScore = s.score;
            }
            if (rank > rankLimit) break;

            RankEntry entry = new RankEntry();
            entry.rank = rank;
            entry.stat = s;
            entry.user = u;
            result.add(entry);
        }
        return result;
    }

    /** 명예의 전당 공개 여부 설정 (설정 화면 토글). 끄면 랭킹에서 빠진다 */
    public Task<Void> updateRankingVisibility(String uid, boolean visible) {
        return db.collection(FirestorePaths.USERS).document(uid).update("hof_public", visible);
    }

    /**
     * users 문서를 한 번에 읽는다. 결과: { uid: User }
     * 조회가 하나라도 실패하면 전체를 실패로 돌려준다. (일부만 빠진 랭킹을 보여 주지 않도록)
     */
    public Task<Map<String, User>> loadUsers(List<String> uids) {
        List<Task<QuerySnapshot>> tasks = new ArrayList<>();
        for (int i = 0; i < uids.size(); i += WHERE_IN_MAX) {
            List<String> chunk = uids.subList(i, Math.min(i + WHERE_IN_MAX, uids.size()));
            tasks.add(db.collection(FirestorePaths.USERS)
                    .whereIn(FieldPath.documentId(), new ArrayList<>(chunk))
                    .get());
        }
        return Tasks.whenAll(tasks).continueWith(t -> {
            for (Task<QuerySnapshot> q : tasks) {
                if (!q.isSuccessful()) {
                    throw q.getException() != null ? q.getException()
                            : new IllegalStateException("사용자 정보를 불러오지 못했어요");
                }
            }
            Map<String, User> users = new HashMap<>();
            for (Task<QuerySnapshot> q : tasks) {
                for (QueryDocumentSnapshot doc : q.getResult()) {
                    users.put(doc.getId(), doc.toObject(User.class));
                }
            }
            return users;
        });
    }
}
