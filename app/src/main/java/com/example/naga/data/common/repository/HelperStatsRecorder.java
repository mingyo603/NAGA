package com.example.naga.data.common.repository;

import com.google.android.gms.tasks.Task;

/**
 * 파트 B가 "귀가 완료" 처리 때 호출하는 명예의 전당 반영 함수의 "약속".
 * 구현은 파트 C의 data/hof/FirestoreHelperStatsRecorder (도움 1번 = 1점).
 *   HelperStatsRecorder recorder = new FirestoreHelperStatsRecorder(FirebaseFirestore.getInstance());
 *
 * 사용 예 (파트 B, 도우미가 맡은 하원 건이 귀가 완료됐을 때만):
 *   helperStatsRecorder.recordHelp(kgId, helperUid);
 */
public interface HelperStatsRecorder {

    /**
     * kindergartens/{kgId}/helper_stats/{이번 달 yyyyMM}_{helperUid} 문서의
     * help_count를 1 올리고 score를 점수 규칙만큼 올린다. 문서가 없으면 만든다.
     * 보호자가 자기 아이를 데려간 건에는 호출하지 않는다.
     *
     * @param kgId      유치원 ID
     * @param helperUid 도우미 UID (요청을 수락하고 하원시킨 보호자)
     */
    Task<Void> recordHelp(String kgId, String helperUid);
}