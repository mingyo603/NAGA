package com.example.naga;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputFilter;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

public class MyPageActivity extends AppCompatActivity {

    // 설정값을 기기에 저장하기 위한 저장소
    private SharedPreferences preferences;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_my_page);

        // 기존 시스템 바 여백 처리
        BottomTabNavigator.applySystemBars(
                findViewById(R.id.my_page_root)
        );

        // 기존 공통 TabBar 연결
        BottomTabNavigator.setup(
                this,
                BottomTabNavigator.MY_PAGE
        );

        // 설정값 저장소 준비
        preferences = getSharedPreferences(
                "mypage_settings",
                MODE_PRIVATE
        );

        // 설정 스위치 연결
        setupSwitches();

        // 프로필 이름 편집 기능
        setupProfileEdit();

        // 집 주소 수정 기능
        setupHomeAddressEdit();

        // 개인정보 처리방침 및 이용약관
        setupPolicyDialogs();
    }


    // 로컬 테스트용 프로필 이름 편집
    private void setupProfileEdit() {

        TextView nameView = findViewById(R.id.my_profile_name);
        TextView avatarView = findViewById(R.id.my_profile_avatar);

        // 기존 화면의 이름을 기본값으로 사용
        String defaultName = nameView.getText().toString();

        String savedName = preferences.getString(
                "demo_profile_name",
                defaultName
        );

        if (savedName == null || savedName.trim().isEmpty()) {
            savedName = defaultName;
        }

        nameView.setText(savedName);
        avatarView.setText(savedName.substring(0, 1));

        // 기존 프로필 편집 버튼 연결
        findViewById(R.id.btn_my_profile_edit)
                .setOnClickListener(v -> {

                    EditText input = new EditText(this);
                    input.setSingleLine(true);
                    input.setFilters(new InputFilter[]{
                            new InputFilter.LengthFilter(5)
                    });
                    input.setText(nameView.getText());
                    input.setSelection(input.getText().length());

                    AlertDialog dialog = new AlertDialog.Builder(this)
                            .setTitle("프로필 이름 수정")
                            .setView(input)
                            .setNegativeButton("취소", null)
                            .setPositiveButton("저장", null)
                            .create();

                    dialog.setOnShowListener(ignored -> {

                        dialog.getButton(
                                AlertDialog.BUTTON_POSITIVE
                        ).setOnClickListener(button -> {

                            String newName =
                                    input.getText().toString().trim();

                            if (newName.isEmpty()) {
                                input.setError("이름을 입력해 주세요.");
                                return;
                            }

                            // 로컬 테스트 데이터 저장
                            preferences.edit()
                                    .putString("demo_profile_name", newName)
                                    .apply();

                            // 화면에 즉시 반영
                            nameView.setText(newName);
                            avatarView.setText(
                                    newName.substring(0, 1)
                            );

                            dialog.dismiss();
                        });
                    });

                    dialog.show();
                });
    }


    // 로컬 테스트용 집 주소 수정
    private void setupHomeAddressEdit() {

        TextView addressView =
                findViewById(R.id.text_my_home_address);

        // XML에 적힌 기존 주소를 기본값으로 사용
        String defaultAddress =
                addressView.getText().toString();

        String savedAddress = preferences.getString(
                "demo_home_address",
                defaultAddress
        );

        if (savedAddress == null
                || savedAddress.trim().isEmpty()) {
            savedAddress = defaultAddress;
        }

        addressView.setText(savedAddress);

        // 집 주소 항목 클릭 시 수정 팝업 표시
        findViewById(R.id.row_my_home_address)
                .setOnClickListener(v -> {

                    EditText input = new EditText(this);

                    input.setSingleLine(true);
                    input.setHint("집 주소를 입력해 주세요");
                    input.setText(addressView.getText());
                    input.setSelection(input.length());

                    AlertDialog dialog =
                            new AlertDialog.Builder(this)
                                    .setTitle("집 주소 수정")
                                    .setMessage(
                                            "현재는 화면 테스트용 주소입니다. "
                                                    + "실제 위치 등록은 백엔드 연동 후 적용됩니다."
                                    )
                                    .setView(input)
                                    .setNegativeButton("취소", null)
                                    .setPositiveButton("저장", null)
                                    .create();

                    dialog.setOnShowListener(ignored -> {

                        dialog.getButton(
                                AlertDialog.BUTTON_POSITIVE
                        ).setOnClickListener(button -> {

                            String newAddress =
                                    input.getText()
                                            .toString()
                                            .trim();

                            // 빈 주소 저장 방지
                            if (newAddress.isEmpty()) {
                                input.setError(
                                        "집 주소를 입력해 주세요."
                                );
                                return;
                            }

                            // 테스트용 주소 저장
                            preferences.edit()
                                    .putString(
                                            "demo_home_address",
                                            newAddress
                                    )
                                    .apply();

                            // 마이페이지에 즉시 반영
                            addressView.setText(newAddress);

                            dialog.dismiss();
                        });
                    });

                    dialog.show();
                });
    }


    // 설정 스위치 5개 연결
    private void setupSwitches() {

        // 하원 요청 알림 - 기본 ON
        bindSwitch(
                R.id.switch_my_request_alert,
                "request_alert",
                true
        );

        // 인계 진행 알림 - 기본 ON
        bindSwitch(
                R.id.switch_my_handover_alert,
                "handover_alert",
                true
        );

        // 채팅 알림 - 기본 ON
        bindSwitch(
                R.id.switch_my_chat_alert,
                "chat_alert",
                true
        );

        // 하원 부탁 받기 - 기본 OFF
        bindSwitch(
                R.id.switch_my_accept_requests,
                "accept_requests",
                false
        );

        // 실시간 위치 공유 - 기본 ON
        bindSwitch(
                R.id.switch_my_live_location,
                "live_location",
                true
        );
    }

    // 스위치 상태 저장 및 복원
    private void bindSwitch(
            int switchId,
            String preferenceKey,
            boolean defaultValue
    ) {

        SwitchCompat settingSwitch =
                findViewById(switchId);

        // 이전에 저장한 값 불러오기
        boolean savedValue = preferences.getBoolean(
                preferenceKey,
                defaultValue
        );

        // 저장된 상태로 스위치 표시
        settingSwitch.setChecked(savedValue);

        // 사용자가 스위치를 변경하면 저장
        settingSwitch.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {

                    preferences.edit()
                            .putBoolean(
                                    preferenceKey,
                                    isChecked
                            )
                            .apply();
                }
        );
    }

    // 개인정보 처리방침 및 이용약관
    private void setupPolicyDialogs() {

        // 개인정보 처리방침 클릭
        findViewById(R.id.btn_my_privacy_policy)
                .setOnClickListener(v -> {

                    showPolicyDialog(
                            "개인정보 처리방침",
                            "개인정보 처리방침 내용은 "
                                    + "추후 확정된 문서로 교체할 예정입니다."
                    );
                });

        // 이용약관 클릭
        findViewById(R.id.btn_my_terms)
                .setOnClickListener(v -> {

                    showPolicyDialog(
                            "이용약관",
                            "이용약관 내용은 "
                                    + "추후 확정된 문서로 교체할 예정입니다."
                    );
                });
    }

    // 대화상자 표시
    private void showPolicyDialog(
            String title,
            String message
    ) {

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("닫기", null)
                .show();
    }
}
