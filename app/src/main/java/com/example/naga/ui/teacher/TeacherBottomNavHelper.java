package com.example.naga.ui.teacher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.naga.R;

public class TeacherBottomNavHelper {

    public static final int HOME = 0;
    public static final int CHILDREN = 1;
    public static final int MYPAGE = 2;

    static final int SELECTED_COLOR = Color.parseColor("#FFB21E");
    static final int NORMAL_COLOR = Color.parseColor("#999999");

    public static void setup(Activity activity, int selectedTab) {

        applyInsets(activity);

        View bottomNav = activity.findViewById(R.id.bottom_navigation);

        if (bottomNav == null) {
            return;
        }

        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadii(new float[]{
                dp(activity, 22), dp(activity, 22),
                dp(activity, 22), dp(activity, 22),
                0, 0, 0, 0
        });

        bottomNav.setBackground(background);
        bottomNav.setElevation(dp(activity, 8));

        setTab(activity, HOME, selectedTab);
        setTab(activity, CHILDREN, selectedTab);
        setTab(activity, MYPAGE, selectedTab);

        View navHome = activity.findViewById(R.id.nav_home);
        View navChildren = activity.findViewById(R.id.nav_children);
        View navMypage = activity.findViewById(R.id.nav_mypage);

        if (navHome != null) {
            navHome.setOnClickListener(v -> {
                if (selectedTab != HOME) {
                    navigate(
                            activity,
                            MainTeacherActivity.class,
                            selectedTab,
                            HOME
                    );
                }
            });
        }

        if (navChildren != null) {
            navChildren.setOnClickListener(v -> {
                if (selectedTab != CHILDREN) {
                    navigate(
                            activity,
                            JoinRequestActivity.class,
                            selectedTab,
                            CHILDREN
                    );
                }
            });
        }

        if (navMypage != null) {
            navMypage.setOnClickListener(v -> {
                if (selectedTab != MYPAGE) {
                    navigate(
                            activity,
                            TeacherMypageActivity.class,
                            selectedTab,
                            MYPAGE
                    );
                }
            });
        }
    }

    static void navigate(
            Activity activity,
            Class<?> target,
            int currentTab,
            int targetTab
    ) {

        Intent intent = new Intent(activity, target);

        // 기존 화면이 있다면 재사용하고
        // 해당 화면 위에 쌓인 화면은 제거
        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP |
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
        );

        activity.startActivity(intent);

        if (targetTab > currentTab) {

            // 오른쪽 탭으로 이동
            activity.overridePendingTransition(
                    R.anim.slide_in_right,
                    R.anim.slide_out_left
            );

        } else {

            // 왼쪽 탭으로 이동
            activity.overridePendingTransition(
                    R.anim.slide_in_left,
                    R.anim.slide_out_right
            );
        }

        activity.finish();
    }

    static void setTab(Activity activity, int tab, int selectedTab) {

        int color = tab == selectedTab
                ? SELECTED_COLOR
                : NORMAL_COLOR;

        int iconId;
        int labelId;
        int indicatorId;

        if (tab == HOME) {
            iconId = R.id.icon_home;
            labelId = R.id.label_home;
            indicatorId = R.id.indicator_home;

        } else if (tab == CHILDREN) {
            iconId = R.id.icon_children;
            labelId = R.id.label_children;
            indicatorId = R.id.indicator_children;

        } else {
            iconId = R.id.icon_mypage;
            labelId = R.id.label_mypage;
            indicatorId = R.id.indicator_mypage;
        }

        ImageView icon = activity.findViewById(iconId);
        TextView label = activity.findViewById(labelId);
        View indicator = activity.findViewById(indicatorId);

        if (icon != null) {
            icon.setColorFilter(color);
        }

        if (label != null) {
            label.setTextColor(color);
            label.setTypeface(
                    null,
                    tab == selectedTab
                            ? android.graphics.Typeface.BOLD
                            : android.graphics.Typeface.NORMAL
            );
        }

        if (indicator != null) {
            indicator.setBackgroundColor(
                    tab == selectedTab
                            ? SELECTED_COLOR
                            : Color.TRANSPARENT
            );
        }
    }

    static void applyInsets(Activity activity) {

        WindowCompat.setDecorFitsSystemWindows(
                activity.getWindow(),
                false
        );

        activity.getWindow().setStatusBarColor(Color.TRANSPARENT);
        activity.getWindow().setNavigationBarColor(Color.TRANSPARENT);

        View root = activity.findViewById(R.id.main_root);
        View bottomNav = activity.findViewById(R.id.bottom_navigation);

        if (root == null || bottomNav == null) {
            return;
        }

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {

            Insets statusInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.statusBars()
            );

            Insets navigationInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.navigationBars()
            );

            view.setPadding(
                    view.getPaddingLeft(),
                    statusInsets.top,
                    view.getPaddingRight(),
                    view.getPaddingBottom()
            );

            ViewGroup.MarginLayoutParams params =
                    (ViewGroup.MarginLayoutParams) bottomNav.getLayoutParams();

            params.bottomMargin = navigationInsets.bottom;
            bottomNav.setLayoutParams(params);

            return windowInsets;
        });

        ViewCompat.requestApplyInsets(root);
    }

    static int dp(Activity activity, int value) {
        return (int) (
                value * activity.getResources()
                        .getDisplayMetrics().density + 0.5f
        );
    }
}
