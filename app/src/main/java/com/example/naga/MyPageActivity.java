package com.example.naga;

import android.content.SharedPreferences;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import com.example.naga.ui.auth.AddressSearchActivity;
import com.google.firebase.firestore.GeoPoint;
import com.example.naga.data.user.UserRepository;
import com.example.naga.data.common.model.UserPrivate;
import com.google.android.gms.tasks.Task;
import com.example.naga.data.common.model.NotiType;

public class MyPageActivity extends AppCompatActivity {

    // 설정값을 기기에 저장하기 위한 저장소
    private SharedPreferences preferences;
    private UserRepository userRepository;

    // 현재 수정 중인 주소 ID
    private String editingAddressId;

    // 주소 수정용 검색 결과 처리
    private final ActivityResultLauncher<Intent> editAddressLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {

                        String addressId = editingAddressId;
                        editingAddressId = null;

                        if (result.getResultCode() != RESULT_OK
                                || result.getData() == null
                                || addressId == null) {
                            return;
                        }

                        Intent data = result.getData();

                        String roadAddress =
                                data.getStringExtra("address");

                        double latitude =
                                data.getDoubleExtra("latitude", Double.NaN);

                        double longitude =
                                data.getDoubleExtra("longitude", Double.NaN);

                        if (roadAddress == null
                                || roadAddress.trim().isEmpty()
                                || !Double.isFinite(latitude)
                                || !Double.isFinite(longitude)
                                || latitude < -90 || latitude > 90
                                || longitude < -180 || longitude > 180) {

                            Toast.makeText(
                                    this,
                                    "주소 정보를 가져오지 못했습니다.",
                                    Toast.LENGTH_SHORT
                            ).show();

                            return;
                        }

                        GeoPoint geo =
                                new GeoPoint(latitude, longitude);

                        userRepository.getCurrentUserPrivate()
                                .addOnSuccessListener(userPrivate -> {

                                    if (isFinishing() || isDestroyed()) {
                                        return;
                                    }

                                    UserPrivate.Address address =
                                            userPrivate.addresses == null
                                                    ? null
                                                    : userPrivate.addresses.get(addressId);

                                    if (address == null) {

                                        Toast.makeText(
                                                this,
                                                "수정할 주소가 없습니다.",
                                                Toast.LENGTH_SHORT
                                        ).show();

                                        setupHomeAddressEdit();
                                        return;
                                    }

                                    showEditAddressDialog(
                                            addressId,
                                            address,
                                            roadAddress,
                                            geo
                                    );
                                })
                                .addOnFailureListener(e -> {

                                    if (isFinishing() || isDestroyed()) {
                                        return;
                                    }

                                    Toast.makeText(
                                            this,
                                            "주소 조회에 실패했습니다.",
                                            Toast.LENGTH_SHORT
                                    ).show();
                                });
                    }
            );

    private final ActivityResultLauncher<Intent> addAddressLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {

                        if (result.getResultCode() != RESULT_OK
                                || result.getData() == null) {
                            return;
                        }

                        Intent data = result.getData();

                        String roadAddress =
                                data.getStringExtra("address");

                        double latitude =
                                data.getDoubleExtra("latitude", Double.NaN);

                        double longitude =
                                data.getDoubleExtra("longitude", Double.NaN);

                        if (roadAddress == null
                                || roadAddress.trim().isEmpty()
                                || !Double.isFinite(latitude)
                                || !Double.isFinite(longitude)
                                || latitude < -90 || latitude > 90
                                || longitude < -180 || longitude > 180) {

                            Toast.makeText(
                                    this,
                                    "주소 정보를 가져오지 못했습니다.",
                                    Toast.LENGTH_SHORT
                            ).show();

                            return;
                        }

                        showAddAddressDialog(
                                roadAddress,
                                new GeoPoint(latitude, longitude)
                        );
                    }
            );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            editingAddressId =
                    savedInstanceState.getString("editing_address_id");
        }

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_my_page);
        userRepository = new UserRepository();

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



    // 실제 사용자 프로필 이름 조회 및 수정
    private void setupProfileEdit() {

        TextView nameView = findViewById(R.id.my_profile_name);
        TextView avatarView = findViewById(R.id.my_profile_avatar);

        // 사용자 정보를 불러오기 전에는 편집 버튼 비활성화
        findViewById(R.id.btn_my_profile_edit).setEnabled(false);

        nameView.setText("불러오는 중...");
        avatarView.setText("");

        String uid = userRepository.getCurrentUserId();

        // 실제 사용자 이름 조회
        userRepository.getCurrentUserInfo()
                .addOnSuccessListener(user -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    String name = user.name;

                    if (name == null || name.trim().isEmpty()) {
                        nameView.setText("");
                        avatarView.setText("?");
                    } else {
                        nameView.setText(name);
                        avatarView.setText(name.substring(0, 1));
                    }

                    findViewById(R.id.btn_my_profile_edit)
                            .setEnabled(true);
                })
                .addOnFailureListener(e -> {

                    nameView.setText("이름 불러오기 실패");

                    Toast.makeText(
                            this,
                            "프로필 정보를 불러오지 못했습니다.",
                            Toast.LENGTH_SHORT
                    ).show();
                });

        // 프로필 편집 버튼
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

                            // 중복 저장 방지
                            button.setEnabled(false);

                            // 실제 사용자 이름 저장
                            userRepository.updateUserName(uid, newName)
                                    .addOnSuccessListener(unused -> {

                                        if (isFinishing() || isDestroyed()) {
                                            return;
                                        }

                                        nameView.setText(newName);
                                        avatarView.setText(
                                                newName.substring(0, 1)
                                        );

                                        Toast.makeText(
                                                this,
                                                "이름이 수정되었습니다.",
                                                Toast.LENGTH_SHORT
                                        ).show();

                                        dialog.dismiss();
                                    })
                                    .addOnFailureListener(e -> {

                                        button.setEnabled(true);

                                        Toast.makeText(
                                                this,
                                                "이름 수정에 실패했습니다.",
                                                Toast.LENGTH_SHORT
                                        ).show();
                                    });
                        });
                    });

                    dialog.show();
                });
    }




    // 실제 사용자 주소 조회

    // 실제 사용자 주소 조회 및 주소 관리
    private void setupHomeAddressEdit() {

        TextView addressView =
                findViewById(R.id.text_my_home_address);

        View addressRow =
                findViewById(R.id.row_my_home_address);

        addressView.setText("불러오는 중...");
        addressRow.setEnabled(false);

        userRepository.getCurrentUserPrivate()
                .addOnSuccessListener(userPrivate -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    addressView.setText("등록된 주소 없음");

                    Map<String, UserPrivate.Address> addresses =
                            userPrivate.addresses;

                    ArrayList<String> addressIds = new ArrayList<>();
                    ArrayList<String> addressLabels = new ArrayList<>();

                    if (addresses != null) {

                        for (Map.Entry<String, UserPrivate.Address> entry
                                : addresses.entrySet()) {

                            UserPrivate.Address address = entry.getValue();

                            String fullAddress =
                                    getFullAddress(address);

                            if (address.is_primary) {
                                addressView.setText(fullAddress);
                            }

                            String label =
                                    (address.is_primary ? "[대표 주소] " : "")
                                            + address.nickname
                                            + "\n"
                                            + fullAddress;

                            addressIds.add(entry.getKey());
                            addressLabels.add(label);
                        }
                    }

                    addressRow.setEnabled(true);

                    addressRow.setOnClickListener(v -> {

                        AlertDialog.Builder builder =
                                new AlertDialog.Builder(this)
                                        .setTitle("주소 관리")
                                        .setNeutralButton("주소 추가",
                                                (dialog, which) -> {

                                                    Intent intent = new Intent(
                                                            this,
                                                            AddressSearchActivity.class
                                                    );

                                                    addAddressLauncher.launch(intent);
                                                })
                                        .setPositiveButton("닫기", null);

                        if (addressLabels.isEmpty()) {

                            builder.setMessage(
                                    "등록된 주소가 없습니다."
                            );

                        } else {

                            builder.setItems(
                                    addressLabels.toArray(new String[0]),
                                    (dialog, which) -> {

                                        String addressId =
                                                addressIds.get(which);

                                        showAddressOptions(
                                                addressId,
                                                addresses.get(addressId),
                                                addresses.size()
                                        );
                                    }
                            );
                        }

                        builder.show();
                    });
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    addressView.setText("주소 불러오기 실패");

                    addressRow.setEnabled(true);
                    addressRow.setOnClickListener(
                            v -> setupHomeAddressEdit()
                    );

                    Toast.makeText(
                            this,
                            "주소 정보를 불러오지 못했습니다.",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }




    // 검색한 주소의 별칭 및 상세 주소 입력
    private void showAddAddressDialog(
            String roadAddress,
            GeoPoint geo
    ) {

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);

        int padding = (int) (
                20 * getResources().getDisplayMetrics().density
        );

        layout.setPadding(padding, padding, padding, padding);

        TextView roadView = new TextView(this);
        roadView.setText(roadAddress);

        EditText nicknameInput = new EditText(this);
        nicknameInput.setHint("주소 별칭 (집, 회사 등)");
        nicknameInput.setSingleLine(true);
        nicknameInput.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(20)
        });

        EditText detailInput = new EditText(this);
        detailInput.setHint("상세 주소 (선택)");
        detailInput.setSingleLine(true);

        layout.addView(roadView);
        layout.addView(nicknameInput);
        layout.addView(detailInput);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("주소 추가")
                .setView(layout)
                .setNegativeButton("취소", null)
                .setPositiveButton("저장", null)
                .create();

        dialog.setOnShowListener(ignored -> {

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(button -> {

                        String nickname =
                                nicknameInput.getText()
                                        .toString().trim();

                        String detail =
                                detailInput.getText()
                                        .toString().trim();

                        if (nickname.isEmpty()) {
                            nicknameInput.setError(
                                    "주소 별칭을 입력해 주세요."
                            );
                            return;
                        }

                        button.setEnabled(false);
                        dialog.setCancelable(false);

                        dialog.getButton(
                                AlertDialog.BUTTON_NEGATIVE
                        ).setEnabled(false);

                        userRepository.addAddress(
                                        userRepository.getCurrentUserId(),
                                        nickname,
                                        roadAddress,
                                        detail,
                                        geo
                                )
                                .addOnSuccessListener(addressId -> {

                                    if (isFinishing() || isDestroyed()) {
                                        return;
                                    }

                                    dialog.dismiss();

                                    Toast.makeText(
                                            this,
                                            "주소가 추가되었습니다.",
                                            Toast.LENGTH_SHORT
                                    ).show();

                                    // 실제 주소 목록 다시 조회
                                    setupHomeAddressEdit();
                                })
                                .addOnFailureListener(e -> {

                                    if (isFinishing() || isDestroyed()) {
                                        return;
                                    }

                                    button.setEnabled(true);
                                    dialog.setCancelable(true);

                                    dialog.getButton(
                                            AlertDialog.BUTTON_NEGATIVE
                                    ).setEnabled(true);

                                    Toast.makeText(
                                            this,
                                            "주소 추가 실패: " + e.getMessage(),
                                            Toast.LENGTH_LONG
                                    ).show();
                                });
                    });
        });

        dialog.show();
    }


    // 도로명 주소와 상세 주소 결합
    private String getFullAddress(UserPrivate.Address address) {

        String fullAddress = address.road_address;

        if (address.detail != null
                && !address.detail.trim().isEmpty()) {

            fullAddress += " " + address.detail;
        }

        return fullAddress;
    }


    // 선택한 주소의 관리 메뉴
    private void showAddressOptions(
            String addressId,
            UserPrivate.Address address,
            int addressCount
    ) {

        ArrayList<String> options = new ArrayList<>();

        options.add("별칭 및 상세 주소 수정");
        options.add("도로명 주소 변경");

        if (!address.is_primary) {
            options.add("대표 주소로 설정");
        }

        if (!address.is_primary && addressCount > 1) {
            options.add("주소 삭제");
        }

        new AlertDialog.Builder(this)
                .setTitle(
                        address.nickname
                                + (address.is_primary ? " (대표 주소)" : "")
                )
                .setItems(
                        options.toArray(new String[0]),
                        (dialog, which) -> {

                            String selected = options.get(which);

                            switch (selected) {

                                case "별칭 및 상세 주소 수정":

                                    showEditAddressDialog(
                                            addressId,
                                            address,
                                            address.road_address,
                                            address.geo
                                    );

                                    break;

                                case "도로명 주소 변경":

                                    editingAddressId = addressId;

                                    editAddressLauncher.launch(
                                            new Intent(
                                                    this,
                                                    AddressSearchActivity.class
                                            )
                                    );

                                    break;

                                case "대표 주소로 설정":

                                    confirmPrimaryAddress(
                                            addressId,
                                            address
                                    );

                                    break;

                                case "주소 삭제":

                                    confirmDeleteAddress(
                                            addressId,
                                            address
                                    );

                                    break;
                            }
                        }
                )
                .setNegativeButton("닫기", null)
                .show();
    }


    // 주소 별칭, 도로명 주소, 상세 주소 수정
    private void showEditAddressDialog(
            String addressId,
            UserPrivate.Address address,
            String roadAddress,
            GeoPoint geo
    ) {

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);

        int padding = (int) (
                20 * getResources().getDisplayMetrics().density
        );

        layout.setPadding(padding, padding, padding, padding);

        TextView roadView = new TextView(this);
        roadView.setText(roadAddress);

        EditText nicknameInput = new EditText(this);
        nicknameInput.setSingleLine(true);
        nicknameInput.setHint("주소 별칭");

        nicknameInput.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(20)
        });

        nicknameInput.setText(address.nickname);

        EditText detailInput = new EditText(this);
        detailInput.setSingleLine(true);
        detailInput.setHint("상세 주소 (선택)");
        detailInput.setText(address.detail);

        layout.addView(roadView);
        layout.addView(nicknameInput);
        layout.addView(detailInput);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("주소 수정")
                .setView(layout)
                .setNegativeButton("취소", null)
                .setPositiveButton("저장", null)
                .create();

        dialog.setOnShowListener(ignored -> {

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(button -> {

                        String nickname =
                                nicknameInput.getText()
                                        .toString().trim();

                        String detail =
                                detailInput.getText()
                                        .toString().trim();

                        if (nickname.isEmpty()) {

                            nicknameInput.setError(
                                    "주소 별칭을 입력해 주세요."
                            );

                            return;
                        }

                        button.setEnabled(false);
                        dialog.setCancelable(false);

                        dialog.getButton(
                                AlertDialog.BUTTON_NEGATIVE
                        ).setEnabled(false);

                        userRepository.updateAddress(
                                        userRepository.getCurrentUserId(),
                                        addressId,
                                        nickname,
                                        roadAddress,
                                        detail,
                                        geo
                                )
                                .addOnSuccessListener(unused -> {

                                    if (isFinishing() || isDestroyed()) {
                                        return;
                                    }

                                    dialog.dismiss();

                                    Toast.makeText(
                                            this,
                                            "주소가 수정되었습니다.",
                                            Toast.LENGTH_SHORT
                                    ).show();

                                    setupHomeAddressEdit();
                                })
                                .addOnFailureListener(e -> {

                                    if (isFinishing() || isDestroyed()) {
                                        return;
                                    }

                                    button.setEnabled(true);
                                    dialog.setCancelable(true);

                                    dialog.getButton(
                                            AlertDialog.BUTTON_NEGATIVE
                                    ).setEnabled(true);

                                    Toast.makeText(
                                            this,
                                            "주소 수정 실패: " + e.getMessage(),
                                            Toast.LENGTH_LONG
                                    ).show();
                                });
                    });
        });

        dialog.show();
    }


    // 대표 주소 변경 확인
    private void confirmPrimaryAddress(
            String addressId,
            UserPrivate.Address address
    ) {

        new AlertDialog.Builder(this)
                .setTitle("대표 주소 설정")
                .setMessage(
                        address.nickname
                                + "을(를) 대표 주소로 설정하시겠습니까?"
                )
                .setNegativeButton("취소", null)
                .setPositiveButton("설정", (dialog, which) -> {

                    executeAddressAction(
                            userRepository.setPrimaryAddress(
                                    userRepository.getCurrentUserId(),
                                    addressId
                            ),
                            "대표 주소가 변경되었습니다."
                    );
                })
                .show();
    }


    // 주소 삭제 확인
    private void confirmDeleteAddress(
            String addressId,
            UserPrivate.Address address
    ) {

        if (address.is_primary) {

            Toast.makeText(
                    this,
                    "대표 주소는 삭제할 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("주소 삭제")
                .setMessage(
                        address.nickname
                                + " 주소를 삭제하시겠습니까?"
                )
                .setNegativeButton("취소", null)
                .setPositiveButton("삭제", (dialog, which) -> {

                    executeAddressAction(
                            userRepository.deleteAddress(
                                    userRepository.getCurrentUserId(),
                                    addressId
                            ),
                            "주소가 삭제되었습니다."
                    );
                })
                .show();
    }


    // 주소 변경 결과 처리 및 목록 갱신
    private void executeAddressAction(
            Task<Void> task,
            String successMessage
    ) {

        findViewById(R.id.row_my_home_address)
                .setEnabled(false);

        task.addOnSuccessListener(unused -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    Toast.makeText(
                            this,
                            successMessage,
                            Toast.LENGTH_SHORT
                    ).show();

                    setupHomeAddressEdit();
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    Toast.makeText(
                            this,
                            "주소 처리 실패: " + e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();

                    setupHomeAddressEdit();
                });
    }





    // 알림 설정 스위치 ID
    private final int[] notificationSwitchIds = {
            R.id.switch_my_request_alert,
            R.id.switch_my_handover_alert,
            R.id.switch_my_chat_alert
    };

    // Firestore 알림 설정 키
    private final String[] notificationKeys = {
            NotiType.PICKUP_REQUEST.name(),
            NotiType.HANDOVER.name(),
            NotiType.CHAT.name()
    };

    // 설정 스위치 연결
    private void setupSwitches() {

        setupNotificationSwitches();
        setupAcceptRequestsSwitch();

        // 실시간 위치 공유 설정은 백엔드 협의 후 연동
        SwitchCompat locationSwitch =
                findViewById(R.id.switch_my_live_location);

        locationSwitch.setEnabled(false);
        locationSwitch.setText("연동 예정");
    }


    // 알림 설정 불러오기
    private void setupNotificationSwitches() {

        setNotificationSwitchesEnabled(false);

        userRepository.getCurrentUserPrivate()
                .addOnSuccessListener(userPrivate -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    Map<String, Boolean> settings =
                            new HashMap<>();

                    if (userPrivate.notification_settings != null) {
                        settings.putAll(
                                userPrivate.notification_settings
                        );
                    }

                    bindNotificationSwitches(settings);
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    Toast.makeText(
                            this,
                            "알림 설정을 불러오지 못했습니다.",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }


    // 알림 스위치 활성화 및 비활성화
    private void setNotificationSwitchesEnabled(boolean enabled) {

        for (int id : notificationSwitchIds) {

            SwitchCompat settingSwitch = findViewById(id);
            settingSwitch.setEnabled(enabled);
        }
    }


    // 불러온 알림 설정을 화면에 반영
    private void bindNotificationSwitches(
            Map<String, Boolean> settings
    ) {

        for (int i = 0; i < notificationSwitchIds.length; i++) {

            SwitchCompat settingSwitch =
                    findViewById(notificationSwitchIds[i]);

            String key = notificationKeys[i];

            Boolean enabled = settings.get(key);

            // 설정값을 불러올 때 저장 이벤트가 실행되지 않도록 처리
            settingSwitch.setOnCheckedChangeListener(null);
            settingSwitch.setChecked(enabled == null || enabled);

            settingSwitch.setOnCheckedChangeListener(
                    (buttonView, isChecked) ->
                            saveNotificationSetting(
                                    settings,
                                    key,
                                    isChecked
                            )
            );
        }

        setNotificationSwitchesEnabled(true);
    }


    // 변경된 알림 설정 저장
    private void saveNotificationSetting(
            Map<String, Boolean> previousSettings,
            String key,
            boolean enabled
    ) {

        Map<String, Boolean> updatedSettings =
                new HashMap<>(previousSettings);

        updatedSettings.put(key, enabled);
        if (NotiType.PICKUP_REQUEST.name().equals(key)) {

            updatedSettings.put(
                    NotiType.PICKUP_ACCEPTED.name(),
                    enabled
            );

            updatedSettings.put(
                    NotiType.PICKUP_CANCELED.name(),
                    enabled
            );
        }

        // 여러 알림 설정이 동시에 저장되는 것을 방지
        setNotificationSwitchesEnabled(false);

        userRepository.updateNotificationSettings(
                        userRepository.getCurrentUserId(),
                        updatedSettings
                )
                .addOnSuccessListener(unused -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    bindNotificationSwitches(updatedSettings);
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    // 저장 실패 시 기존 설정 복구
                    bindNotificationSwitches(previousSettings);

                    Toast.makeText(
                            this,
                            "알림 설정 저장에 실패했습니다.",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }


    // 하원 부탁 받기 설정 조회
    private void setupAcceptRequestsSwitch() {

        SwitchCompat settingSwitch =
                findViewById(R.id.switch_my_accept_requests);

        settingSwitch.setEnabled(false);
        settingSwitch.setOnCheckedChangeListener(null);

        userRepository.getCurrentUserInfo()
                .addOnSuccessListener(user -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    bindAcceptRequestsSwitch(
                            user.accepts_requests
                    );
                })
                .addOnFailureListener(e -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    Toast.makeText(
                            this,
                            "하원 부탁 받기 설정을 불러오지 못했습니다.",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }


    // 하원 부탁 받기 설정 변경 및 저장
    private void bindAcceptRequestsSwitch(boolean enabled) {

        SwitchCompat settingSwitch =
                findViewById(R.id.switch_my_accept_requests);

        settingSwitch.setOnCheckedChangeListener(null);
        settingSwitch.setChecked(enabled);
        settingSwitch.setEnabled(true);

        settingSwitch.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {

                    settingSwitch.setEnabled(false);

                    userRepository.updateAcceptsRequests(
                                    userRepository.getCurrentUserId(),
                                    isChecked
                            )
                            .addOnSuccessListener(unused -> {

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                bindAcceptRequestsSwitch(isChecked);
                            })
                            .addOnFailureListener(e -> {

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }

                                bindAcceptRequestsSwitch(enabled);

                                Toast.makeText(
                                        this,
                                        "설정 저장에 실패했습니다.",
                                        Toast.LENGTH_SHORT
                                ).show();
                            });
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
    @Override
    protected void onSaveInstanceState(Bundle outState) {

        outState.putString(
                "editing_address_id",
                editingAddressId
        );

        super.onSaveInstanceState(outState);
    }
}
