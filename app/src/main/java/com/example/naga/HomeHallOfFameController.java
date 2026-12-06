package com.example.naga;

import android.util.Log;
import android.widget.TextView;

import com.example.naga.data.common.repository.DataListener;
import com.example.naga.data.hof.FirestoreHelperStatsRecorder;
import com.example.naga.data.hof.HallOfFameRepository;
import com.example.naga.data.hof.HofDates;
import com.example.naga.data.user.UserRepository;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.List;

public class HomeHallOfFameController {

    private static final String TAG = "HomeHallOfFame";

    private static final int RANK_LIMIT = 100;

    private final MainActivity activity;

    private final TextView rankText;
    private final TextView remainingText;

    private final UserRepository userRepository;

    private final HallOfFameRepository hallOfFameRepository;

    private ListenerRegistration rankingRegistration;

    private String myUid;

    private boolean started;

    private int generation;

    public HomeHallOfFameController(MainActivity activity) {

        this.activity = activity;

        rankText = activity.findViewById(
                R.id.text_home_hof_rank
        );

        remainingText = activity.findViewById(
                R.id.text_home_hof_remaining
        );

        userRepository = new UserRepository();

        hallOfFameRepository =
                new HallOfFameRepository(
                        FirebaseFirestore.getInstance()
                );

        showLoading();
    }

    // 홈 화면 진입 시 순위 조회
    public void start() {

        if (started) return;

        started = true;

        loadRanking();
    }

    // 홈 화면 이탈 시 실시간 조회 중단
    public void stop() {

        started = false;

        generation++;

        removeListener();
    }

    private void removeListener() {

        if (rankingRegistration != null) {

            rankingRegistration.remove();

            rankingRegistration = null;
        }
    }

    private boolean isActive(int token) {

        return started

                && token == generation

                && myUid != null

                && myUid.equals(
                userRepository.getCurrentUserId()
        )

                && !activity.isFinishing()

                && !activity.isDestroyed();
    }

    // 실제 사용자 및 순위 조회
    private void loadRanking() {

        removeListener();

        final int token = ++generation;

        myUid = userRepository.getCurrentUserId();

        showLoading();

        if (myUid == null) {

            showState(
                    "미조회",
                    "로그인 정보를 확인해주세요."
            );

            return;
        }

        // 로그인한 학부모의 소속 어린이집 확인
        userRepository.getCurrentUserInfo()

                .addOnSuccessListener(user -> {

                    if (!isActive(token)) return;

                    if (user == null) {

                        showError();

                        return;
                    }

                    // 명예의 전당 비공개 설정 확인
                    if (Boolean.FALSE.equals(user.hof_public)) {

                        showState(
                                "비공개",
                                "명예의 전당 순위가 비공개 상태예요."
                        );

                        return;
                    }

                    String kgId = user.kg_id;

                    if (kgId == null
                            || kgId.trim().isEmpty()) {

                        showState(
                                "미등록",
                                "소속 어린이집을 확인해주세요."
                        );

                        return;
                    }

                    subscribeRanking(kgId, token);
                })

                .addOnFailureListener(e -> {

                    if (!isActive(token)) return;

                    Log.e(
                            TAG,
                            "사용자 정보 조회 실패",
                            e
                    );

                    showError();
                });
    }

    // 이번 달 어린이집 내 순위 실시간 조회
    private void subscribeRanking(
            String kgId,
            int token
    ) {

        String yearMonth =
                HofDates.thisYearMonth();

        rankingRegistration =
                hallOfFameRepository.listenRanking(

                        kgId,

                        yearMonth,

                        RANK_LIMIT,

                        new DataListener<
                                List<HallOfFameRepository.RankEntry>>() {

                            @Override
                            public void onChanged(
                                    List<HallOfFameRepository.RankEntry>
                                            ranking
                            ) {

                                if (!isActive(token)) {

                                    return;
                                }

                                renderRanking(ranking);
                            }

                            @Override
                            public void onError(Exception e) {

                                if (!isActive(token)) {

                                    return;
                                }

                                Log.e(
                                        TAG,
                                        "명예의 전당 조회 실패",
                                        e
                                );

                                showError();
                            }
                        }
                );
    }

    // 순위 조회 결과 표시
    private void renderRanking(
            List<HallOfFameRepository.RankEntry> ranking
    ) {

        if (ranking == null
                || ranking.isEmpty()) {

            showUnranked();

            return;
        }

        HallOfFameRepository.RankEntry myEntry = null;

        // 전체 조회 결과에서 내 순위 찾기
        for (HallOfFameRepository.RankEntry entry
                : ranking) {

            if (entry == null
                    || entry.stat == null) {

                continue;
            }

            if (myUid.equals(entry.stat.user_id)) {

                myEntry = entry;

                break;
            }
        }

        // 현재 조회된 순위에 포함되지 않은 경우
        if (myEntry == null) {

            showUnranked();

            return;
        }

        int myRank = myEntry.rank;

        int myScore = myEntry.stat.score;

        int myHelpCount = myEntry.stat.help_count;

        rankText.setText(
                "나 " + myRank + "위"
        );

        // 공동 1위 포함
        if (myRank == 1) {

            remainingText.setText(
                    "이번 달 1위예요! 현재 하원 도움 "
                            + myHelpCount
                            + "회"
            );

            return;
        }

        // 나보다 점수가 높은 사람 중
        // 가장 가까운 점수를 가진 사람 찾기
        Integer nextScore = null;

        for (HallOfFameRepository.RankEntry entry
                : ranking) {

            if (entry == null
                    || entry.stat == null) {

                continue;
            }

            int score = entry.stat.score;

            if (entry.rank < myRank
                    && score > myScore) {

                if (nextScore == null
                        || score < nextScore) {

                    nextScore = score;
                }
            }
        }

        // 앞 순위 정보가 없는 경우
        if (nextScore == null) {

            remainingText.setText(
                    "이번 달 하원 도움 "
                            + myHelpCount
                            + "회"
            );

            return;
        }

        // 앞 순위와 동점이 되기까지 필요한 점수
        int remainingScore =
                nextScore - myScore;

        // 백엔드의 도움 1회당 점수 기준 사용
        int scorePerHelp =
                FirestoreHelperStatsRecorder.SCORE_PER_HELP;

        if (scorePerHelp <= 0) {

            remainingText.setText(
                    "이번 달 하원 도움 "
                            + myHelpCount
                            + "회"
            );

            return;
        }

        int remainingHelp =
                (int) Math.ceil(
                        (double) remainingScore
                                / scorePerHelp
                );

        remainingText.setText(
                "앞 순위와 동점까지 하원 도움 "
                        + remainingHelp
                        + "회 남았어요!"
        );
    }

    // 아직 조회된 순위에 포함되지 않은 상태
    private void showUnranked() {

        showState(
                "미집계",
                "아직 이번 달 순위에 등록되지 않았어요."
        );
    }

    // 조회 중
    private void showLoading() {

        showState(
                "조회 중",
                "이번 달 하원 도움 순위를 불러오는 중이에요."
        );
    }

    // 조회 실패
    private void showError() {

        showState(
                "미조회",
                "순위를 불러오지 못했어요."
        );
    }

    // 공통 상태 표시
    private void showState(
            String rank,
            String message
    ) {

        rankText.setText(rank);

        remainingText.setText(message);
    }
}
