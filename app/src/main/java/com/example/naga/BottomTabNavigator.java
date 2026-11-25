package com.example.naga;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;

public class BottomTabNavigator {

    public static final int HOME = 0;
    public static final int LOCATION = 1;
    public static final int PICKUP = 2;
    public static final int CHAT = 3;
    public static final int MY_PAGE = 4;

    private static final int SELECTED_COLOR =
            Color.parseColor("#FFAD00");

    private static final int DEFAULT_COLOR =
            Color.parseColor("#929292");

    // 일반 화면용
    public static void setup(
            AppCompatActivity activity,
            int selectedTab
    ) {
        setup(activity, selectedTab, null);
    }

    // 현재 탭을 다시 눌렀을 때 실행할 동작까지 지정
    public static void setup(
            AppCompatActivity activity,
            int selectedTab,
            Runnable onReselect
    ) {

        // 현재 화면에 해당하는 아이콘과 글자만 노란색
        setTabColor(activity,
                R.id.icon_tab_home,
                R.id.text_tab_home,
                selectedTab == HOME);

        setTabColor(activity,
                R.id.icon_tab_location,
                R.id.text_tab_location,
                selectedTab == LOCATION);

        setTabColor(activity,
                R.id.icon_tab_chat,
                R.id.text_tab_chat,
                selectedTab == CHAT);

        setTabColor(activity,
                R.id.icon_tab_mypage,
                R.id.text_tab_mypage,
                selectedTab == MY_PAGE);

        // 가운데 + 버튼은 항상 주황색 원 / 흰색 아이콘 유지
        TextView pickupText =
                activity.findViewById(R.id.text_tab_request);

        pickupText.setTextColor(
                selectedTab == PICKUP
                        ? SELECTED_COLOR : DEFAULT_COLOR
        );

        // 각 탭 클릭 시 화면 이동
        bind(activity, R.id.tab_home,
                HOME, selectedTab, onReselect);

        bind(activity, R.id.tab_location,
                LOCATION, selectedTab, onReselect);

        bind(activity, R.id.tab_request,
                PICKUP, selectedTab, onReselect);

        bind(activity, R.id.btn_tab_plus,
                PICKUP, selectedTab, onReselect);

        bind(activity, R.id.tab_chat,
                CHAT, selectedTab, onReselect);

        bind(activity, R.id.tab_mypage,
                MY_PAGE, selectedTab, onReselect);
    }

    private static void setTabColor(
            AppCompatActivity activity,
            int iconId,
            int textId,
            boolean selected
    ) {
        int color = selected ? SELECTED_COLOR : DEFAULT_COLOR;

        ImageView icon = activity.findViewById(iconId);
        TextView label = activity.findViewById(textId);

        ImageViewCompat.setImageTintList(
                icon,
                ColorStateList.valueOf(color)
        );

        label.setTextColor(color);
    }

    private static void bind(
            AppCompatActivity activity,
            int viewId,
            int destination,
            int selectedTab,
            Runnable onReselect
    ) {
        View button = activity.findViewById(viewId);

        button.setOnClickListener(v -> {

            // 이미 현재 화면이라면 새 Activity를 만들지 않음
            if (destination == selectedTab) {
                if (onReselect != null) {
                    onReselect.run();
                }
                return;
            }

            Class<?> targetClass;

            switch (destination) {
                case HOME:
                    targetClass = MainActivity.class;
                    break;
                case LOCATION:
                    targetClass = LocationActivity.class;
                    break;
                case PICKUP:
                    targetClass = PickupActivity.class;
                    break;
                case CHAT:
                    targetClass = ChatListActivity.class;
                    break;
                case MY_PAGE:
                    targetClass = MyPageActivity.class;
                    break;
                default:
                    return;
            }

            Intent intent = new Intent(activity, targetClass);

            // 홈은 기존 MainActivity가 있으면 재사용
            if (destination == HOME) {
                intent.addFlags(
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                );
            }

            activity.startActivity(intent);

            // 메인 홈은 유지하고, 다른 메인 탭 화면은 정리
            if (!(activity instanceof MainActivity)) {
                activity.finish();
            }
        });
    }

    // 상태 표시줄 / 시스템 내비게이션 바 여백 처리
    public static void applySystemBars(View root) {
        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (view, insets) -> {

                    Insets bars = insets.getInsets(
                            WindowInsetsCompat.Type.systemBars()
                    );

                    view.setPadding(
                            bars.left,
                            bars.top,
                            bars.right,
                            bars.bottom
                    );

                    return insets;
                }
        );
    }
}
