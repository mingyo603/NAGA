package com.example.naga.data.common.model;

import com.google.firebase.firestore.DocumentId;

import java.util.ArrayList;
import java.util.List;

/**
 * kindergartens/{kgId}/helper_stats/{yyyyMM}_{uid}
 * 문서 ID는 FirestorePaths.helperStatId(yyyyMM, uid)로 만든다. 한 사람당 한 달에 문서 1개.
 */
public class HelperStat {

    @DocumentId
    public String stat_id;

    public String user_id;     // 도우미 UID
    public String year_month;  // "2026-11" (이번 달 랭킹 조회용)
    public int help_count;     // 이번 달 도와준 횟수
    public int score;          // 랭킹 점수
    public List<String> pickup_ids = new ArrayList<>();  // 이미 반영한 하원 건 ID (중복 집계 방지)

    public HelperStat() {}
}
