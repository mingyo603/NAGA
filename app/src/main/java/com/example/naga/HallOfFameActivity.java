package com.example.naga;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.data.common.repository.DataListener;
import com.example.naga.data.hof.HallOfFameRepository;
import com.example.naga.data.hof.HofDates;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.data.user.UserRepository;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import android.widget.ImageView;

public class HallOfFameActivity extends AppCompatActivity {
    private static final String TAG = "ParentHof";
    private static final int DEFAULT_TEXT_COLOR = Color.parseColor("#555555");
    private TextView btnCurrent, btnPrevious, btnAll;
    private TextView bannerMonth, bannerSchool, status;
    private View parentRanking;
    private int selectedPeriod = 0;
    private int generation = 0;
    private boolean started = false;
    private ListenerRegistration rankingListener;
    private UserRepository userRepository;
    private KindergartenRepository kindergartenRepository;
    private HallOfFameRepository hallRepository;

    private final int[] initials = {R.id.text_hof_first_initial,
            R.id.text_hof_second_initial, R.id.text_hof_third_initial};
    private final int[] names = {R.id.text_hof_first_name,
            R.id.text_hof_second_name, R.id.text_hof_third_name};
    private final int[] counts = {R.id.text_hof_first_count,
            R.id.text_hof_second_count, R.id.text_hof_third_count};

    private final int[] ranks = {R.id.text_hof_first_rank,
            R.id.text_hof_second_rank, R.id.text_hof_third_rank};

    private final int[] photos = {R.id.img_hof_first_photo,
            R.id.img_hof_second_photo, R.id.img_hof_third_photo};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_hall_of_fame);
        BottomTabNavigator.applySystemBars(findViewById(R.id.hof_root));
        BottomTabNavigator.setup(this, BottomTabNavigator.HOME);
        findViewById(R.id.btn_hof_back).setOnClickListener(v -> finish());
        findViewById(R.id.tab_home).setOnClickListener(v -> goHome());
        btnCurrent = findViewById(R.id.btn_hof_current);
        btnPrevious = findViewById(R.id.btn_hof_previous);
        btnAll = findViewById(R.id.btn_hof_all);
        bannerMonth = findViewById(R.id.text_hof_banner_month);
        bannerSchool = findViewById(R.id.text_hof_banner_school);
        parentRanking = findViewById(R.id.hof_parent_ranking);
        status = findViewById(R.id.hof_status);
        userRepository = new UserRepository();
        kindergartenRepository = new KindergartenRepository();
        hallRepository = new HallOfFameRepository(FirebaseFirestore.getInstance());
        if (savedInstanceState != null) selectedPeriod = savedInstanceState.getInt("period", 0);
        btnCurrent.setOnClickListener(v -> showPeriod(0));
        btnPrevious.setOnClickListener(v -> showPeriod(1));
        btnAll.setOnClickListener(v -> showPeriod(2));
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        showPeriod(selectedPeriod);
    }

    @Override
    protected void onStop() {
        started = false;
        stopRanking();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("period", selectedPeriod);
        super.onSaveInstanceState(outState);
    }

    private void stopRanking() {
        generation++;
        if (rankingListener != null) {
            rankingListener.remove();
            rankingListener = null;
        }
    }

    private boolean active(int token) {
        return started && token == generation && !isFinishing() && !isDestroyed();
    }

    private void goHome() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private void showPeriod(int period) {
        stopRanking();
        selectedPeriod = period;
        updateFilterButton(btnCurrent, period == 0);
        updateFilterButton(btnPrevious, period == 1);
        updateFilterButton(btnAll, period == 2);
        parentRanking.setVisibility(View.GONE);
        if (period == 2) {
            bannerMonth.setText("전체 어린이집 순위");
            bannerSchool.setText("순위 기준 확정 후 적용 예정");
            showStatus("어린이집 순위는 기준 확정 후 표시됩니다.");
            return;
        }
        Calendar month = Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul"));
        if (period == 1) month.add(Calendar.MONTH, -1);
        String yearMonth = HofDates.yearMonth(month.getTime());
        bannerMonth.setText(String.format(Locale.KOREA, "%d월 %s",
                month.get(Calendar.MONTH) + 1,
                period == 0 ? "이달의 하원 천사" : "지난달의 하원 천사"));
        bannerSchool.setText("우리 어린이집 가족들");
        showStatus("순위를 불러오는 중입니다.");
        if (!started) return;
        final int token = generation;
        userRepository.getCurrentUserInfo()
                .addOnSuccessListener(user -> {
                    if (!active(token)) return;
                    if (user == null || user.kg_id == null || user.kg_id.trim().isEmpty()) {
                        showStatus("소속 어린이집 정보가 없습니다.");
                        return;
                    }
                    String kgId = user.kg_id;
                    kindergartenRepository.getKindergarten(kgId)
                            .addOnSuccessListener(kg -> {
                                if (active(token) && kg != null && kg.name != null && !kg.name.trim().isEmpty()) {
                                    bannerSchool.setText("서로 돕는 " + kg.name + " 가족들");
                                }
                            })
                            .addOnFailureListener(e -> Log.w(TAG, "어린이집 이름 조회 실패", e));
                    rankingListener = hallRepository.listenRanking(kgId, yearMonth, 3,
                            new DataListener<List<HallOfFameRepository.RankEntry>>() {
                                @Override
                                public void onChanged(List<HallOfFameRepository.RankEntry> value) {
                                    if (active(token)) renderRanking(value);
                                }
                                @Override
                                public void onError(Exception e) {
                                    if (active(token)) showError("순위를 불러오지 못했습니다.", e);
                                }
                            });
                })
                .addOnFailureListener(e -> {
                    if (active(token)) showError("회원 정보를 불러오지 못했습니다.", e);
                });
    }

    private void renderRanking(List<HallOfFameRepository.RankEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            parentRanking.setVisibility(View.GONE);
            showStatus("해당 월의 하원 도움 기록이 없습니다.");
            return;
        }
        // 175줄 (빈 자리 초기화)
        for (int i = 0; i < 3; i++) setRankingItem(i, null, "—", "기록 없음", "", "—");
        int slot = 0;
        StringBuilder extra = new StringBuilder();
        // Repository가 반환한 순서와 실제 순위를 그대로 사용한다.
        for (HallOfFameRepository.RankEntry entry : entries) {
            if (entry == null || entry.rank < 1 || entry.stat == null || entry.user == null) continue;
            String name = entry.user.name;
            if (name == null || name.trim().isEmpty()) name = "보호자";
            name = name.trim();
            String count = "하원 도움 " + entry.stat.help_count + "회";
            if (slot < 3) {
                // 186~187줄
                String initial = ProfileAvatar.initialOf(name);
                setRankingItem(slot, entry.stat.user_id, initial, name, count, String.valueOf(entry.rank));
            } else {
                if (extra.length() > 0) extra.append('\n');
                extra.append("공동 ").append(entry.rank).append("위 · ")
                        .append(name).append(" · ").append(count);
            }
            slot++;
        }
        if (slot == 0) {
            parentRanking.setVisibility(View.GONE);
            showStatus("해당 월의 하원 도움 기록이 없습니다.");
            return;
        }
        parentRanking.setVisibility(View.VISIBLE);
        if (extra.length() == 0) status.setVisibility(View.GONE);
        else showStatus(extra.toString());
    }

    private void setRankingItem(int index, String uid, String initial, String name, String count, String rank) {
        ProfileAvatar.bind(
                (ImageView) findViewById(photos[index]),
                (TextView) findViewById(initials[index]),
                uid,
                initial);
        ((TextView) findViewById(names[index])).setText(name);
        ((TextView) findViewById(counts[index])).setText(count);
        ((TextView) findViewById(ranks[index])).setText(rank);
    }

    private void updateFilterButton(TextView button, boolean selected) {
        button.setBackgroundResource(selected ? R.drawable.bg_hof_filter_selected : R.drawable.bg_hof_filter_default);
        button.setTextColor(selected ? Color.WHITE : DEFAULT_TEXT_COLOR);
    }

    private void showStatus(String message) {
        status.setText(message);
        status.setVisibility(View.VISIBLE);
    }

    private void showError(String message, Exception e) {
        Log.e(TAG, message, e);
        parentRanking.setVisibility(View.GONE);
        showStatus(message);
    }
}
