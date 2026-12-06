package com.example.naga;

import android.content.SharedPreferences;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.ImageView;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import com.example.naga.data.child.ChildPhotoRepository;
import android.widget.Toast;
import android.widget.LinearLayout;
import android.view.View;

import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.text.SimpleDateFormat;
import java.text.ParsePosition;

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
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.hof.HofDates;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import com.example.naga.data.auth.AuthRepository;
import com.example.naga.data.location.LocationTrackingService;
import com.example.naga.ui.auth.LoginActivity;

public class MyPageActivity extends AppCompatActivity {

    private SharedPreferences preferences;
    private UserRepository userRepository;
    private int profileLoadVersion;
    private final AuthRepository authRepository = new AuthRepository();
    private boolean isLoggingOut = false;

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

                        GeoPoint geo = new GeoPoint(latitude, longitude);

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

    // 주소 추가용 검색 결과 처리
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

        // 집 주소 관리 기능
        setupHomeAddressEdit();

        // 개인정보 처리방침 및 이용약관
        setupPolicyDialogs();

        // 로그아웃 및 회원 탈퇴
        setupAccountActions();
    }

    // 회원정보 수정 화면에서 복귀했을 때 프로필 갱신
    @Override
    protected void onResume() {

        super.onResume();

        setupProfileEdit();
    }

    // 회원정보와 아이 정보는 화면에 돌아올 때마다 다시 읽는다.
    private void setupProfileEdit() {

        TextView nameView = findViewById(R.id.my_profile_name);
        TextView avatarView = findViewById(R.id.my_profile_avatar);
        ImageView photoView = findViewById(R.id.my_profile_photo);
        photoView.setClipToOutline(true);
        photoView.setImageDrawable(null);
        photoView.setVisibility(View.GONE);
        avatarView.setVisibility(View.VISIBLE);
        TextView emailView = findViewById(R.id.my_profile_email);
        TextView detailView = findViewById(R.id.my_profile_detail);

        TextView childName = findViewById(R.id.my_child_name);
        TextView childDetail = findViewById(R.id.my_child_detail);
        TextView childBirth = findViewById(R.id.my_child_birth);

        TextView record = findViewById(R.id.text_my_pickup_record);
        View editButton = findViewById(R.id.btn_my_profile_edit);

        final int version = ++profileLoadVersion;
        final String uid = FirebaseAuth.getInstance().getUid();

        // 회원정보 수정 화면 이동
        editButton.setOnClickListener(v -> {
            if (profileLoadActive(version, uid)) {
                startActivity(new Intent(this, EditProfileActivity.class));
            }
        });

        editButton.setEnabled(false);

        // 데이터 조회 전 기본 화면
        nameView.setText("불러오는 중...");
        avatarView.setText("?");
        emailView.setText("이메일 확인 중");
        detailView.setText("전화번호 확인 중");

        childName.setText("아이 정보 확인 중");
        childDetail.setText("");
        childBirth.setText("");

        record.setText("이번 달 도움 횟수 확인 중");

        // 로그인 여부 확인
        if (uid == null) {
            nameView.setText("로그인이 필요합니다.");
            emailView.setText("");
            detailView.setText("");
            childName.setText("조회할 수 없습니다.");
            record.setText("조회할 수 없습니다.");
            return;
        }

        // 보호자 정보 조회
        userRepository.getCurrentUserInfo()
                .addOnSuccessListener(user -> {

                    if (!profileLoadActive(version, uid)) return;

                    String name =
                            user.name == null ? "" : user.name.trim();

                    nameView.setText(
                            name.isEmpty() ? "이름 없음" : name
                    );

                    if (!name.isEmpty()) {
                        avatarView.setText(
                                name.substring(
                                        0,
                                        name.offsetByCodePoints(0, 1)
                                )
                        );
                    }

                    editButton.setEnabled(true);
                    new ChildPhotoRepository().readParentProfilePhoto(uid)
                            .addOnSuccessListener(bytes -> {
                                if (!profileLoadActive(version, uid) || bytes == null) return;
                                Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                                if (bitmap == null) return;
                                photoView.setImageBitmap(bitmap);
                                photoView.setVisibility(View.VISIBLE);
                                avatarView.setVisibility(View.INVISIBLE);
                            });

                    // 이번 달 도움 횟수 조회
                    loadMonthlyHelpCount(
                            uid,
                            user.kg_id,
                            version,
                            record
                    );

                })
                .addOnFailureListener(e -> {

                    if (!profileLoadActive(version, uid)) return;

                    nameView.setText("이름 불러오기 실패");
                    record.setText("도움 횟수 조회 실패");

                });

        // 보호자 개인정보 조회
        userRepository.getCurrentUserPrivate()
                .addOnSuccessListener(info -> {

                    if (!profileLoadActive(version, uid)) return;

                    // 이메일 표시
                    emailView.setText(
                            nonBlank(info.email)
                                    ? info.email
                                    : "등록된 이메일 없음"
                    );

                    // 현재 휴대폰 번호 표시
                    if (nonBlank(info.phone)) {

                        String phone = info.phone.trim();

                        // 01012345678 → 010-1234-5678
                        if (phone.matches("010[0-9]{8}")) {

                            phone = phone.substring(0, 3)
                                    + "-"
                                    + phone.substring(3, 7)
                                    + "-"
                                    + phone.substring(7);
                        }

                        detailView.setText(phone);

                    } else {

                        detailView.setText("등록된 전화번호 없음");
                    }

                })
                .addOnFailureListener(e -> {

                    if (!profileLoadActive(version, uid)) return;

                    emailView.setText("이메일 조회 실패");
                    detailView.setText("전화번호 조회 실패");

                });

        // 현재 보호자에게 등록된 아이 조회
        new ChildRepository()
                .getChildrenByGuardian(uid)
                .addOnSuccessListener(snapshot -> {

                    if (!profileLoadActive(version, uid)) return;

                    if (snapshot.isEmpty()) {

                        childName.setText("등록된 아이 없음");
                        return;
                    }

                    // 보호자 1명당 아이 1명 정책
                    if (snapshot.size() != 1) {

                        childName.setText(
                                "등록된 아이 정보 확인 필요"
                        );
                        return;
                    }

                    Child child = snapshot.getDocuments()
                            .get(0)
                            .toObject(Child.class);

                    if (child == null) {

                        childName.setText("아이 정보 조회 실패");
                        return;
                    }

                    // 아이 이름 표시
                    childName.setText(
                            nonBlank(child.name)
                                    ? child.name
                                    : "이름 없음"
                    );

                    // 생년월일 및 만 나이 표시
                    String age = formatChildAge(child.birth_date);

                    if (age.startsWith("만 ")) {

                        childBirth.setText(
                                "생년월일 "
                                        + child.birth_date.replace("-", ".")
                                        + " (" + age + ")"
                        );

                    } else {

                        childBirth.setText(
                                "생년월일 확인 필요"
                        );
                    }

                    // 원 가입 상태 확인
                    if (child.status != ChildStatus.APPROVED) {

                        if (child.status == ChildStatus.PENDING) {

                            childDetail.setText("가입 승인 대기");

                        } else if (child.status == ChildStatus.REJECTED) {

                            childDetail.setText("가입 거절");

                        } else {

                            childDetail.setText("원 미가입");
                        }

                        return;
                    }

                    if (!nonBlank(child.kg_id)) {

                        childDetail.setText("소속 유치원 정보 없음");
                        return;
                    }

                    // 유치원과 반 이름을 각각 저장
                    final String[] schoolLabels = {
                            "유치원 확인 중",
                            "반 확인 중"
                    };

                    // 유치원 및 반 조회 결과를 화면에 반영
                    Runnable renderSchool = () -> {

                        if (!profileLoadActive(version, uid)) {
                            return;
                        }

                        childDetail.setText(
                                schoolLabels[0]
                                        + " · "
                                        + schoolLabels[1]
                        );
                    };

                    renderSchool.run();

                    KindergartenRepository kindergartenRepository =
                            new KindergartenRepository();

                    // 실제 유치원 이름 조회
                    kindergartenRepository
                            .getKindergarten(child.kg_id)
                            .addOnSuccessListener(kindergarten -> {

                                schoolLabels[0] =
                                        nonBlank(kindergarten.name)
                                                ? kindergarten.name
                                                : "유치원 이름 없음";

                                renderSchool.run();

                            })
                            .addOnFailureListener(e -> {

                                schoolLabels[0] = "유치원 조회 실패";

                                renderSchool.run();

                            });

                    // 반 ID 확인
                    if (!nonBlank(child.class_id)) {

                        schoolLabels[1] = "반 정보 없음";

                        renderSchool.run();
                        return;
                    }

                    // 실제 반 이름 조회
                    kindergartenRepository
                            .getClass(child.kg_id, child.class_id)
                            .addOnSuccessListener(kgClass -> {

                                schoolLabels[1] =
                                        nonBlank(kgClass.name)
                                                ? kgClass.name
                                                : "반 이름 없음";

                                renderSchool.run();

                            })
                            .addOnFailureListener(e -> {

                                schoolLabels[1] = "반 조회 실패";

                                renderSchool.run();

                            });

                })
                .addOnFailureListener(e -> {

                    if (!profileLoadActive(version, uid)) return;

                    childName.setText("아이 정보 조회 실패");

                });
    }


    // 현재 화면과 로그인 계정이 유효한지 확인
    private boolean profileLoadActive(int version, String uid) {

        return !isFinishing()
                && !isDestroyed()
                && version == profileLoadVersion
                && uid != null
                && uid.equals(FirebaseAuth.getInstance().getUid());
    }


    // 문자열이 비어 있는지 확인
    private static boolean nonBlank(String value) {

        return value != null && !value.trim().isEmpty();
    }


    // 해당 월의 실제 도움 횟수 조회
    private void loadMonthlyHelpCount(
            String uid,
            String kgId,
            int version,
            TextView record) {

        if (!nonBlank(kgId)) {
            record.setText("소속 기관 없음");
            return;
        }

        Date now = new Date();

        String month = HofDates.yearMonth(now);

        String statId = FirestorePaths.helperStatId(
                HofDates.compactMonth(now),
                uid
        );

        FirestorePaths.helperStats(
                        FirebaseFirestore.getInstance(),
                        kgId
                )
                .document(statId)
                .get(Source.SERVER)
                .addOnSuccessListener(snapshot -> {

                    if (!profileLoadActive(version, uid)) return;

                    // 조회 중 월이 바뀌었다면 새 월 기준으로 다시 조회
                    if (!month.equals(HofDates.thisYearMonth())) {

                        record.setText("이번 달 도움 횟수 확인 중");

                        loadMonthlyHelpCount(
                                uid,
                                kgId,
                                version,
                                record
                        );

                        return;
                    }

                    // 이번 달 도움 기록이 없으면 0회
                    if (!snapshot.exists()) {

                        record.setText("이번 달 도움 0회");
                        return;
                    }

                    Object count = snapshot.get("help_count");

                    // 통계 데이터 유효성 확인
                    if (!(count instanceof Long)
                            || (Long) count < 0
                            || !uid.equals(snapshot.getString("user_id"))
                            || !month.equals(snapshot.getString("year_month"))) {

                        record.setText("도움 횟수 정보 확인 필요");
                        return;
                    }

                    record.setText(
                            "이번 달 도움 " + count + "회"
                    );

                })
                .addOnFailureListener(e -> {

                    if (profileLoadActive(version, uid)) {
                        record.setText("도움 횟수 조회 실패");
                    }

                });
    }


    // 생년월일을 기준으로 만 나이 계산
    private static String formatChildAge(String birthDate) {

        if (!nonBlank(birthDate)
                || !birthDate.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {

            return "나이 미등록";
        }

        TimeZone zone = TimeZone.getTimeZone("Asia/Seoul");

        SimpleDateFormat format =
                new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA);

        format.setTimeZone(zone);
        format.setLenient(false);

        ParsePosition position = new ParsePosition(0);
        Date date = format.parse(birthDate, position);

        if (date == null
                || position.getIndex() != birthDate.length()) {

            return "나이 확인 필요";
        }

        Calendar birth = Calendar.getInstance(zone);
        birth.setTime(date);

        Calendar today = Calendar.getInstance(zone);

        if (birth.after(today)) {
            return "나이 확인 필요";
        }

        int age =
                today.get(Calendar.YEAR)
                        - birth.get(Calendar.YEAR);

        int month =
                today.get(Calendar.MONTH)
                        - birth.get(Calendar.MONTH);

        // 올해 생일이 지나지 않았으면 한 살 차감
        if (month < 0
                || (month == 0
                && today.get(Calendar.DAY_OF_MONTH)
                < birth.get(Calendar.DAY_OF_MONTH))) {

            age--;
        }

        return "만 " + age + "세";
    }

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

                            String fullAddress = getFullAddress(address);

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
                                        .setNeutralButton(
                                                "주소 추가",
                                                (dialog, which) -> {

                                                    Intent intent = new Intent(
                                                            this,
                                                            AddressSearchActivity.class
                                                    );

                                                    addAddressLauncher.launch(intent);
                                                }
                                        )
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
                        address.nickname + " 주소를 삭제하시겠습니까?"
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

        // 실시간 위치 공유는 필수 기능이므로 ON 상태로 고정
        SwitchCompat locationSwitch =
                findViewById(R.id.switch_my_live_location);

        locationSwitch.setOnCheckedChangeListener(null);
        locationSwitch.setChecked(true);
        locationSwitch.setEnabled(false);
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

        // 하원 요청, 수락, 취소 알림 통합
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

        // 중복 저장 방지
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

        findViewById(R.id.btn_my_privacy_policy)
                .setOnClickListener(v -> {

                    showPolicyDialog(
                            "개인정보 처리방침",
                            "개인정보 처리방침 내용은 "
                                    + "추후 확정된 문서로 교체할 예정입니다."
                    );
                });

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

    // 화면 재생성 시 수정 중인 주소 ID 유지
    @Override
    protected void onSaveInstanceState(Bundle outState) {

        outState.putString(
                "editing_address_id",
                editingAddressId
        );

        super.onSaveInstanceState(outState);
    }
    // 로그아웃 및 회원 탈퇴 버튼 연결
    private void setupAccountActions() {

        findViewById(R.id.btn_my_logout)
                .setOnClickListener(v -> showLogoutDialog(false));

        findViewById(R.id.btn_my_delete_account)
                .setOnClickListener(v -> showLogoutDialog(true));
    }


    // 로그아웃 및 회원 탈퇴 확인 팝업
    private void showLogoutDialog(boolean withdrawal) {

        if (isLoggingOut) return;

        String title = withdrawal
                ? "회원 탈퇴"
                : "로그아웃";

        String message = withdrawal
                ? "회원 탈퇴 기능은 준비 중입니다.\n"
                  + "현재는 계정을 삭제하지 않고 로그아웃만 진행합니다."
                : "로그아웃 하시겠어요?\n"
                  + "대리 하원 중이라면 위치 공유가 중단됩니다.";

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("취소", null)
                .setPositiveButton("로그아웃", (dialog, which) -> {
                    logout();
                })
                .show();
    }


    // 로그아웃 처리
    private void logout() {

        if (isLoggingOut) return;

        isLoggingOut = true;

        AlertDialog progressDialog = new AlertDialog.Builder(this)
                .setTitle("로그아웃")
                .setMessage("로그아웃 중입니다...")
                .setCancelable(false)
                .create();

        progressDialog.show();

        authRepository.logout()
                .addOnCompleteListener(task -> {

                    boolean signedOut =
                            authRepository.getCurrentUser() == null;

                    // 로그아웃 성공 시 기존 위치 추적 서비스 종료
                    if (signedOut) {
                        LocationTrackingService.stop(
                                getApplicationContext()
                        );
                    }

                    if (isFinishing() || isDestroyed()) return;

                    progressDialog.dismiss();

                    isLoggingOut = false;

                    if (!signedOut) {

                        Toast.makeText(
                                this,
                                "로그아웃에 실패했습니다. 다시 시도해주세요.",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    Toast.makeText(
                            this,
                            "로그아웃되었습니다.",
                            Toast.LENGTH_SHORT
                    ).show();

                    moveToLogin();
                });
    }


    // 로그인 화면 이동 및 이전 화면 기록 제거
    private void moveToLogin() {

        Intent intent = new Intent(
                this,
                LoginActivity.class
        );

        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);

        finish();
    }
}