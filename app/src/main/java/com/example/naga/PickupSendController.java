package com.example.naga;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AlertDialog;

import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.common.FirestorePaths;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.ChildStatus;
import com.example.naga.data.common.model.DailyPickup;
import com.example.naga.data.common.model.PickupStatus;
import com.example.naga.data.common.model.PickupTarget;
import com.example.naga.data.common.model.User;
import com.example.naga.data.common.model.UserPrivate;
import com.example.naga.data.noti.FirestoreNotificationSender;
import com.example.naga.data.pickup.PickupRepository;
import com.example.naga.data.pickup.PickupRequestRepository;
import com.example.naga.data.user.UserRepository;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;

public class PickupSendController {

    private static final String TAG = "PickupSend";

    private static final TimeZone KST =
            TimeZone.getTimeZone("Asia/Seoul");

    private final PickupActivity activity;

    private final FirebaseFirestore db =
            FirebaseFirestore.getInstance();

    private final UserRepository userRepository;
    private final PickupRepository pickupRepository;
    private final PickupRequestRepository requestRepository;

    private final ChildRepository childRepository =
            new ChildRepository();

    private final ActivityResultLauncher<Intent> editLauncher;

    private final List<Child> children =
            new ArrayList<>();

    private final Map<String, UserPrivate.Address> addresses =
            new LinkedHashMap<>();

    private final List<PickupRequestRepository.NearbyGuardian>
            candidates = new ArrayList<>();

    private final List<PickupTarget> sentTargets =
            new ArrayList<>();

    private final Map<String, String> targetNames =
            new HashMap<>();

    private final Set<String> requestedNames =
            new HashSet<>();

    private View root;

    private ListenerRegistration pickupRegistration;
    private ListenerRegistration targetRegistration;

    private String uid;

    private User currentUser;

    private Child selectedChild;
    private DailyPickup pickup;

    private String selectedDate = PickupRepository.today();

    private String selectedAddress;
    private String primaryAddress;

    private String draftMessage = "";

    private boolean started;
    private boolean loaded;
    private boolean loading;
    private boolean pickupLoading;
    private boolean candidateLoading;
    private boolean targetsLoaded;

    private boolean busy;

    private String error = "";
    private String candidateError = "";

    private int generation;
    private int candidateGeneration;

    public PickupSendController(
            PickupActivity activity,
            UserRepository userRepository,
            PickupRequestRepository requestRepository,
            ActivityResultLauncher<Intent> editLauncher
    ) {

        this.activity = activity;
        this.userRepository = userRepository;
        this.requestRepository = requestRepository;
        this.editLauncher = editLauncher;

        pickupRepository = new PickupRepository(
                db,
                new FirestoreNotificationSender(db)
        );
    }

    // ────────────────────────────────
    // 화면 연결 및 생명주기
    // ────────────────────────────────

    public void attach(View root) {

        this.root = root;

        text(R.id.tvChildInfo)
                .setOnClickListener(v -> selectChild());

        text(R.id.tvPickupDate)
                .setOnClickListener(v -> selectDate());

        root.findViewById(R.id.btn_edit_pickup_info)
                .setOnClickListener(v -> openEdit());

        render();

        if (started) {

            if (!loaded) {

                loadUserData();

            } else {

                observePickup();
            }
        }
    }

    public void detach() {

        removeListeners();

        root = null;
        loading = false;
    }

    public void start() {

        started = true;

        if (root == null) return;

        String currentUid =
                userRepository.getCurrentUserId();

        if (!loaded
                || !Objects.equals(uid, currentUid)) {

            loadUserData();

        } else {

            observePickup();
        }
    }

    public void refreshExpiry() {
        if (started && root != null && !busy) {
            render();
        }
    }

    public void stop() {

        started = false;

        removeListeners();

        loading = false;
    }

    private void removeListeners() {

        generation++;
        candidateGeneration++;

        if (pickupRegistration != null) {

            pickupRegistration.remove();
            pickupRegistration = null;
        }

        if (targetRegistration != null) {

            targetRegistration.remove();
            targetRegistration = null;
        }
    }

    private boolean sameUser() {

        return uid != null

                && uid.equals(
                userRepository.getCurrentUserId()
        )

                && !activity.isFinishing()

                && !activity.isDestroyed();
    }

    private boolean isActive(int token) {

        return started

                && root != null

                && generation == token

                && sameUser();
    }

    // ────────────────────────────────
    // 실제 사용자·자녀·주소 조회
    // ────────────────────────────────

    private void loadUserData() {

        if (root == null || loading) return;

        removeListeners();

        final int token = generation;

        uid = userRepository.getCurrentUserId();

        loaded = false;
        loading = true;
        error = "";

        currentUser = null;
        selectedChild = null;
        pickup = null;

        children.clear();
        addresses.clear();
        candidates.clear();
        sentTargets.clear();

        selectedDate = PickupRepository.today();

        primaryAddress = null;
        selectedAddress = null;

        draftMessage = "";

        if (uid == null) {

            loading = false;

            error = "로그인 정보를 확인해주세요.";

            render();
            return;
        }

        render();

        Task<User> userTask =
                userRepository.getCurrentUserInfo();

        Task<UserPrivate> privateTask =
                userRepository.getCurrentUserPrivate();

        Task<QuerySnapshot> childTask =
                childRepository.getChildrenByGuardian(uid);

        Tasks.whenAll(
                userTask,
                privateTask,
                childTask
        ).addOnSuccessListener(unused -> {

            if (!isActive(token)) return;

            currentUser = userTask.getResult();

            for (QueryDocumentSnapshot doc :
                    childTask.getResult()) {

                Child child =
                        doc.toObject(Child.class);

                if (child != null

                        && child.status ==
                        ChildStatus.APPROVED) {

                    child.child_id = doc.getId();

                    children.add(child);
                }
            }

            children.sort((a, b) ->
                    safe(a.name).compareTo(safe(b.name))
            );

            UserPrivate info =
                    privateTask.getResult();

            loadAddresses(info);

            loading = false;
            loaded = true;

            if (!children.isEmpty()) {

                selectedChild = children.get(0);

                observePickup();

            } else {

                render();
            }

        }).addOnFailureListener(e -> {

            if (!isActive(token)) return;

            loading = false;
            loaded = false;

            error = "회원정보 조회에 실패했습니다.";

            Log.e(TAG, error, e);

            render();
        });
    }

    private void loadAddresses(UserPrivate info) {

        if (info == null || info.addresses == null) {

            return;
        }

        List<String> ids =
                new ArrayList<>(info.addresses.keySet());

        ids.sort(String::compareTo);

        for (String id : ids) {

            UserPrivate.Address address =
                    info.addresses.get(id);

            if (address == null

                    || safe(address.road_address).isEmpty()) {

                continue;
            }

            String base =
                    safe(address.nickname).isEmpty()

                            ? address.road_address

                            : address.nickname + " · "
                              + address.road_address;

            if (!safe(address.detail).isEmpty()) {

                base += " " + address.detail;
            }

            String label = base;

            int index = 2;

            while (addresses.containsKey(label)) {

                label = base + " (" + index++ + ")";
            }

            addresses.put(label, address);

            if (address.is_primary) {

                primaryAddress = label;
            }
        }

        selectedAddress = primaryAddress;

        if (selectedAddress == null
                && !addresses.isEmpty()) {

            selectedAddress =
                    addresses.keySet().iterator().next();
        }
    }

    // ────────────────────────────────
    // 자녀 및 날짜 선택
    // ────────────────────────────────

    private void selectChild() {

        if (busy || children.size() <= 1) return;

        String[] names =
                new String[children.size()];

        for (int i = 0; i < children.size(); i++) {

            names[i] = children.get(i).name;
        }

        new AlertDialog.Builder(activity)

                .setTitle("하원할 아이 선택")

                .setItems(names, (dialog, which) -> {

                    if (busy || !sameUser()) return;

                    selectedChild = children.get(which);

                    selectedDate = PickupRepository.today();

                    resetDraft();

                    observePickup();
                })

                .setNegativeButton("닫기", null)

                .show();
    }

    private void selectDate() {

        if (!loaded || busy || selectedChild == null) {

            return;
        }

        Calendar day = Calendar.getInstance(KST);

        String[] labels =
                new String[
                        PickupRequestRepository
                                .REQUEST_DAYS_AHEAD + 1
                        ];

        String[] keys =
                new String[labels.length];

        for (int i = 0; i < labels.length; i++) {

            labels[i] = format(
                    "M월 d일 (E)",
                    day.getTime()
            );

            keys[i] = format(
                    "yyyy-MM-dd",
                    day.getTime()
            );

            day.add(Calendar.DATE, 1);
        }

        new AlertDialog.Builder(activity)

                .setTitle("하원 날짜 선택")

                .setItems(labels, (dialog, which) -> {

                    if (busy || !sameUser()) return;

                    selectedDate = keys[which];

                    resetDraft();

                    observePickup();
                })

                .setNegativeButton("닫기", null)

                .show();
    }

    private void resetDraft() {

        draftMessage = "";

        selectedAddress = primaryAddress;

        if (selectedAddress == null
                && !addresses.isEmpty()) {

            selectedAddress =
                    addresses.keySet().iterator().next();
        }
    }

    // ────────────────────────────────
    // 실제 하원 일정 조회
    // ────────────────────────────────

    private void observePickup() {

        removeListeners();

        pickup = null;

        candidates.clear();
        sentTargets.clear();

        targetNames.clear();
        requestedNames.clear();

        targetsLoaded = false;
        candidateLoading = false;
        candidateError = "";

        error = "";

        if (!started
                || root == null
                || !loaded
                || selectedChild == null
                || !sameUser()) {

            render();
            return;
        }

        final int token = generation;

        pickupLoading = true;

        render();

        String pickupId = FirestorePaths.pickupId(
                selectedChild.child_id,
                selectedDate.replace("-", "")
        );

        pickupRegistration = db

                .collection(FirestorePaths.DAILY_PICKUPS)

                .document(pickupId)

                .addSnapshotListener((snapshot, e) -> {

                    if (!isActive(token)) return;

                    pickupLoading = false;

                    if (e != null) {

                        error = "하원 일정 조회에 실패했습니다.";

                        pickup = null;

                        Log.e(TAG, error, e);

                        render();
                        return;
                    }

                    error = "";

                    pickup = snapshot != null
                            && snapshot.exists()

                            ? snapshot.toObject(DailyPickup.class)

                            : null;

                    if (pickup != null) {

                        pickup.pickup_id = pickupId;

                        if (targetRegistration == null) {

                            observeSentTargets(
                                    pickupId,
                                    token
                            );
                        }
                    }

                    loadCandidates(token);

                    render();
                });
    }

    private boolean pendingRequest() {

        return pickup != null

                && Objects.equals(
                pickup.request_status,
                PickupStatus.REQUEST_PENDING
        );
    }

    private boolean acceptedRequest() {

        return pickup != null

                && Objects.equals(
                pickup.request_status,
                PickupStatus.REQUEST_ACCEPTED
        );
    }

    private boolean lockedSchedule() {

        return pendingRequest() || acceptedRequest();
    }

    private boolean expiredRequest() {

        return pendingRequest()

                && PickupRequestRepository
                .isRequestTimedOut(pickup);
    }

    private boolean validFutureSchedule() {

        return pickup != null

                && pickup.status == PickupStatus.WAITING

                && pickup.scheduled_time != null

                && pickup.scheduled_time.toDate().getTime()
                > System.currentTimeMillis()

                && PickupRequestRepository.isRequestableDate(
                pickup.pickup_date
        );
    }

    // ────────────────────────────────
    // 하원 정보 수정 화면
    // ────────────────────────────────

    private void openEdit() {

        if (!loaded
                || busy
                || pickupLoading
                || selectedChild == null
                || !error.isEmpty()) {

            return;
        }

        if (lockedSchedule()) {

            toast("요청 중이거나 수락된 일정은 수정할 수 없어요.");

            return;
        }

        if (pickup != null

                && pickup.status != PickupStatus.WAITING) {

            toast("이미 진행된 하원은 수정할 수 없어요.");

            return;
        }

        Intent intent = new Intent(
                activity,
                PickupEditActivity.class
        );

        intent.putStringArrayListExtra(

                PickupEditActivity.EXTRA_SAVED_ADDRESSES,

                new ArrayList<>(addresses.keySet())
        );

        intent.putExtra(

                PickupEditActivity.EXTRA_CURRENT_ADDRESS,

                selectedAddress
        );

        intent.putExtra(

                PickupEditActivity.EXTRA_REQUEST_MESSAGE,

                draftMessage
        );

        long currentTime = getEditInitialTime();

        if (currentTime > 0) {

            intent.putExtra(

                    PickupEditActivity.EXTRA_CURRENT_DATE_TIME,

                    currentTime
            );
        }

        editLauncher.launch(intent);
    }

    private long getEditInitialTime() {

        if (pickup != null

                && pickup.scheduled_time != null

                && pickup.scheduled_time.toDate().getTime()
                > System.currentTimeMillis()) {

            return pickup.scheduled_time.toDate().getTime();
        }

        // 실제 일정이 없으면 수정 화면의 초기 선택값만 제공
        // 이 값 자체로 Firestore에 저장하지 않음
        try {

            SimpleDateFormat formatter =
                    new SimpleDateFormat(
                            "yyyy-MM-dd",
                            Locale.KOREA
                    );

            formatter.setTimeZone(KST);

            Calendar chosen =
                    Calendar.getInstance(KST);

            chosen.setTime(
                    formatter.parse(selectedDate)
            );

            chosen.set(Calendar.HOUR_OF_DAY, 16);
            chosen.set(Calendar.MINUTE, 0);

            if (chosen.getTimeInMillis()
                    > System.currentTimeMillis()) {

                return chosen.getTimeInMillis();
            }

        } catch (Exception ignored) {
        }

        return -1L;
    }

    // 수정 화면에서 반환한 데이터 처리
    public void applyEdit(Intent data) {

        if (data == null
                || busy
                || !loaded
                || selectedChild == null
                || !sameUser()) {

            return;
        }

        String newAddress = selectedAddress;

        String newMessage = draftMessage;

        if (data.getBooleanExtra(

                PickupEditActivity.EXTRA_ADDRESS_CHANGED,

                false
        )) {

            String address = data.getStringExtra(
                    PickupEditActivity.EXTRA_ADDRESS
            );

            if (addresses.containsKey(address)) {

                newAddress = address;
            }
        }

        if (data.getBooleanExtra(

                PickupEditActivity.EXTRA_MESSAGE_CHANGED,

                false
        )) {

            newMessage = safe(

                    data.getStringExtra(
                            PickupEditActivity.EXTRA_MESSAGE
                    )
            );
        }

        final String addressToSave = newAddress;

        final String messageToSave = newMessage;

        boolean timeChanged = data.getBooleanExtra(

                PickupEditActivity.EXTRA_DATE_TIME_CHANGED,

                false
        );

        // 주소 및 메시지는 실제 요청 시 저장
        if (!timeChanged) {

            if (lockedSchedule()) {

                toast("이미 요청이 진행 중인 일정입니다.");

                return;
            }

            selectedAddress = addressToSave;

            draftMessage = messageToSave;

            render();

            return;
        }

        long millis = data.getLongExtra(

                PickupEditActivity.EXTRA_DATE_TIME,

                -1L
        );

        String dateKey = format(
                "yyyy-MM-dd",
                new Date(millis)
        );

        if (millis <= System.currentTimeMillis()

                || !PickupRequestRepository.isRequestableDate(
                dateKey
        )) {

            toast("오늘부터 7일 이내의 미래 시간을 선택해주세요.");

            return;
        }

        busy = true;

        render();

        // 실제 Firestore 하원 일정 등록·수정
        // guardianId = null : 기존 담당자 유지 또는 주 보호자 사용
        pickupRepository.saveSchedule(

                selectedChild.child_id,

                new Timestamp(new Date(millis)),

                null

        ).addOnSuccessListener(saved -> {

            busy = false;

            if (!sameUser()) return;

            selectedDate = dateKey;

            selectedAddress = addressToSave;

            draftMessage = messageToSave;

            toast("하원 일정이 저장되었습니다.");

            if (started && root != null) {

                observePickup();
            }

        }).addOnFailureListener(e -> {

            busy = false;

            if (!sameUser()) return;

            Log.e(TAG, "하원 일정 저장 실패", e);

            toast(
                    "하원 일정 저장 실패: "
                            + e.getMessage()
            );

            render();
        });
    }

    // ────────────────────────────────
    // 실제 요청 가능한 보호자 조회
    // ────────────────────────────────

    private void loadCandidates(int token) {

        int candidateToken = ++candidateGeneration;

        candidates.clear();

        candidateError = "";
        candidateLoading = false;

        if (!validFutureSchedule()

                || acceptedRequest()

                || expiredRequest()

                || (pendingRequest()
                && !Objects.equals(
                pickup.requested_by,
                uid
        ))) {

            return;
        }

        if (currentUser == null
                || currentUser.home_geo == null) {

            candidateError =
                    "마이페이지에서 대표 주소를 등록해주세요.";

            return;
        }

        candidateLoading = true;

        requestRepository.findNearbyGuardians(

                pickup,

                uid,

                currentUser.home_geo

        ).addOnSuccessListener(result -> {

            if (!isActive(token)

                    || candidateToken != candidateGeneration) {

                return;
            }

            candidateLoading = false;

            candidates.clear();

            if (result != null) {

                candidates.addAll(result);
            }

            render();

        }).addOnFailureListener(e -> {

            if (!isActive(token)

                    || candidateToken != candidateGeneration) {

                return;
            }

            candidateLoading = false;

            candidateError =
                    "요청 가능한 보호자 조회에 실패했습니다.";

            Log.e(TAG, candidateError, e);

            render();
        });
    }

    // ────────────────────────────────
    // 보낸 요청 실시간 조회
    // ────────────────────────────────

    private void observeSentTargets(
            String pickupId,
            int token
    ) {

        targetRegistration =
                requestRepository.listenSentTargets(

                        pickupId,

                        new PickupRepository.Listener<
                                List<PickupTarget>>() {

                            @Override
                            public void onChanged(
                                    List<PickupTarget> result
                            ) {

                                if (!isActive(token)) return;

                                targetsLoaded = true;

                                sentTargets.clear();

                                if (result != null) {

                                    sentTargets.addAll(result);
                                }

                                loadTargetNames(token);

                                render();
                            }

                            @Override
                            public void onError(Exception e) {

                                if (!isActive(token)) return;

                                targetsLoaded = false;

                                Log.e(
                                        TAG,
                                        "보낸 요청 조회 실패",
                                        e
                                );

                                render();
                            }
                        }
                );
    }

    private void loadTargetNames(int token) {

        for (PickupTarget target : sentTargets) {

            if (target == null

                    || target.user_id == null

                    || !requestedNames.add(target.user_id)) {

                continue;
            }

            String targetUid = target.user_id;

            userRepository.getUser(targetUid)

                    .addOnSuccessListener(user -> {

                        if (!isActive(token)) return;

                        if (user != null) {

                            targetNames.put(
                                    targetUid,
                                    safe(user.name)
                            );
                        }

                        render();
                    })

                    .addOnFailureListener(e ->

                            Log.w(
                                    TAG,
                                    "보호자 이름 조회 실패",
                                    e
                            )
                    );
        }
    }

    private PickupTarget findTarget(String targetUid) {

        for (PickupTarget target : sentTargets) {

            if (target != null

                    && Objects.equals(
                    target.user_id,
                    targetUid
            )) {

                return target;
            }
        }

        return null;
    }

    private String responseText(PickupTarget target) {

        switch (target.response) {

            case PickupStatus.RESPONSE_WAITING:

                return expiredRequest()
                        ? "요청 만료"
                        : "요청 보냄 · 수락 대기 중";

            case PickupStatus.RESPONSE_ACCEPTED:

                return "수락 완료";

            case PickupStatus.RESPONSE_REJECTED:

                return "요청 거절";

            case PickupStatus.RESPONSE_EXPIRED:

                return "요청 마감";

            default:

                return "응답 확인 중";
        }
    }

    // ────────────────────────────────
    // 실제 하원 요청 보내기
    // ────────────────────────────────

    private boolean canSend(
            PickupRequestRepository.NearbyGuardian candidate
    ) {

        if (!sameUser()

                || busy

                || pickupLoading

                || !targetsLoaded

                || !validFutureSchedule()

                || acceptedRequest()

                || expiredRequest()

                || candidate == null

                || candidate.user == null

                || candidate.user.user_id == null) {

            return false;
        }

        if (pendingRequest()) {

            return Objects.equals(
                    pickup.requested_by,
                    uid
            )

                    && findTarget(
                    candidate.user.user_id
            ) == null;
        }

        UserPrivate.Address address =
                addresses.get(selectedAddress);

        return address != null

                && address.geo != null;
    }

    private void confirmSend(
            PickupRequestRepository.NearbyGuardian candidate
    ) {

        if (!canSend(candidate)) return;

        final int token = generation;

        new AlertDialog.Builder(activity)

                .setTitle("하원 요청 보내기")

                .setMessage(

                        safe(candidate.user.name)

                                + "님에게 하원 도움을 요청하시겠습니까?"

                                + "\n\n하원 시간: "

                                + format(

                                "M월 d일 (E) a h:mm",

                                pickup.scheduled_time.toDate()
                        )
                )

                .setNegativeButton("닫기", null)

                .setPositiveButton("요청 보내기", (d, w) -> {

                    if (!isActive(token)) return;

                    sendRequest(candidate);
                })

                .show();
    }

    private void sendRequest(
            PickupRequestRepository.NearbyGuardian candidate
    ) {

        if (!canSend(candidate)) return;

        String pickupId = pickup.pickup_id;

        String message = draftMessage;

        GeoPoint destination;

        String destinationLabel;

        // 진행 중인 요청은 최초 메시지와 목적지 유지
        if (pendingRequest()) {

            destination = pickup.dest_geo;

            destinationLabel = pickup.dest_label;

            message = pickup.request_message;

        } else {

            UserPrivate.Address address =
                    addresses.get(selectedAddress);

            if (address == null || address.geo == null) {

                toast("좌표가 등록된 주소를 선택해주세요.");

                return;
            }

            destination = address.geo;

            // 백엔드의 dest_label에는 목적지 별칭 저장
            destinationLabel =
                    safe(address.nickname).isEmpty()

                            ? "선택한 주소"

                            : address.nickname;
        }

        busy = true;

        render();

        requestRepository.sendRequest(

                pickupId,

                uid,

                message,

                candidate,

                destination,

                destinationLabel

        ).addOnSuccessListener(unused -> {

            busy = false;

            if (!sameUser()) return;

            toast("하원 요청을 보냈습니다.");

            if (started && root != null) {

                observePickup();
            }

        }).addOnFailureListener(e -> {

            busy = false;

            if (!sameUser()) return;

            Log.e(TAG, "하원 요청 전송 실패", e);

            toast(
                    "요청 전송 실패: "
                            + e.getMessage()
            );

            if (started && root != null) {

                observePickup();
            }
        });
    }

    // ────────────────────────────────
    // 요청하기 화면 표시
    // ────────────────────────────────

    private void render() {

        if (root == null) return;

        TextView childName =
                text(R.id.tvChildInfo);

        TextView childInitial =
                text(R.id.tvPickupChildInitial);

        TextView childAge =
                text(R.id.tvPickupChildAge);

        childName.setText(

                selectedChild == null

                        ? (loading
                           ? "불러오는 중"
                           : "등록된 자녀 없음")

                        : safe(selectedChild.name)
                          + (children.size() > 1 ? " ▾" : "")
        );

        childInitial.setText(

                selectedChild == null

                        ? "-"

                        : initial(selectedChild.name)
        );

        childAge.setText(
                getAgeText(selectedChild)
        );

        childName.setClickable(
                !busy && children.size() > 1
        );

        String timeText = selectedDate;

        if (pickup != null
                && pickup.scheduled_time != null) {

            timeText = format(

                    "M월 d일 (E)\na h:mm",

                    pickup.scheduled_time.toDate()
            );

        } else {

            timeText += "\n시간 미정";
        }

        setSectionText(

                R.id.tvPickupDate,

                "하원 시간 ▾",

                timeText
        );

        String placeText;

        String messageText;

        if (lockedSchedule()) {

            placeText = safe(pickup.dest_label).isEmpty()

                    ? "요청 보호자 집"

                    : pickup.dest_label;

            messageText = safe(pickup.request_message);

        } else {

            placeText = selectedAddress == null

                    ? "저장된 주소 없음"

                    : selectedAddress;

            messageText = draftMessage;
        }

        setSectionText(

                R.id.tvPickupPlace,

                "하원 장소",

                placeText
        );

        setSectionText(

                R.id.tvRequestMessage,

                "요청 메시지 (선택)",

                messageText.isEmpty()

                        ? "입력된 메시지 없음"

                        : messageText
        );

        boolean editable = loaded

                && !busy

                && !pickupLoading

                && selectedChild != null

                && error.isEmpty()

                && !lockedSchedule()

                && (pickup == null
                || pickup.status == PickupStatus.WAITING);

        View editButton = root.findViewById(
                R.id.btn_edit_pickup_info
        );

        editButton.setEnabled(editable);

        editButton.setAlpha(
                editable ? 1f : 0.5f
        );

        renderGuardianCards();
    }

    private void renderGuardianCards() {

        LinearLayout container = root.findViewById(
                R.id.container_nearby_guardians
        );

        container.removeAllViews();

        if (!error.isEmpty()) {

            addMessage(container, error);

            return;
        }

        if (loading || !loaded || pickupLoading) {

            addMessage(
                    container,
                    "하원 정보를 불러오는 중입니다."
            );

            return;
        }

        if (selectedChild == null) {

            addMessage(
                    container,
                    "승인된 자녀 정보가 없습니다."
            );

            return;
        }

        if (expiredRequest()) {

            addMessage(
                    container,
                    "요청 유효시간이 지났습니다."
            );
        }

        if (acceptedRequest()) {

            addMessage(
                    container,
                    "대리 하원 요청이 수락되었습니다."
            );

        } else if (pendingRequest()
                && !expiredRequest()) {

            addMessage(
                    container,
                    "하원 요청이 진행 중입니다."
            );

        } else if (pickup != null

                && Objects.equals(

                pickup.request_status,

                PickupStatus.REQUEST_CANCELED
        )) {

            addMessage(
                    container,
                    "이전 하원 요청이 취소되었습니다."
            );

        } else if (pickup != null

                && Objects.equals(

                pickup.request_status,

                PickupStatus.REQUEST_EXPIRED
        )) {

            addMessage(
                    container,
                    "이전 하원 요청이 만료되었습니다."
            );
        }

        Set<String> shownIds = new HashSet<>();

        // 진행 중 또는 수락된 요청의 응답 상태 표시
        if (lockedSchedule()) {

            for (PickupTarget target : sentTargets) {

                if (target == null
                        || target.user_id == null) {

                    continue;
                }

                String name =
                        targetNames.get(target.user_id);

                addGuardianCard(

                        container,

                        safe(name).isEmpty()
                                ? "보호자"
                                : name,

                        target.distance_m,

                        responseText(target),

                        null
                );

                shownIds.add(target.user_id);
            }
        }

        if (acceptedRequest() || expiredRequest()) {

            return;
        }

        if (!validFutureSchedule()) {

            addMessage(

                    container,

                    pickup == null
                            || pickup.scheduled_time == null

                            ? "하원 시간을 먼저 등록해주세요."

                            : "현재 요청 가능한 하원 일정이 아닙니다."
            );

            return;
        }

        if (pendingRequest()

                && !Objects.equals(
                pickup.requested_by,
                uid
        )) {

            addMessage(
                    container,
                    "다른 등록 보호자가 보낸 요청입니다."
            );

            return;
        }

        if (!targetsLoaded) {

            addMessage(
                    container,
                    "보낸 요청 정보를 확인 중입니다."
            );

            return;
        }

        if (candidateLoading) {

            addMessage(
                    container,
                    "요청 가능한 보호자를 불러오는 중입니다."
            );

            return;
        }

        if (!candidateError.isEmpty()) {

            addMessage(container, candidateError);

            return;
        }

        if (!pendingRequest()) {

            UserPrivate.Address address =
                    addresses.get(selectedAddress);

            if (address == null || address.geo == null) {

                addMessage(
                        container,
                        "좌표가 등록된 하원 장소를 선택해주세요."
                );
            }
        }

        int count = 0;

        for (PickupRequestRepository.NearbyGuardian candidate
                : candidates) {

            if (candidate == null

                    || candidate.user == null

                    || candidate.user.user_id == null

                    || shownIds.contains(
                    candidate.user.user_id
            )) {

                continue;
            }

            addGuardianCard(

                    container,

                    safe(candidate.user.name),

                    candidate.distance_m,

                    "하원 요청 가능",

                    candidate
            );

            count++;
        }

        if (count == 0) {

            addMessage(

                    container,

                    shownIds.isEmpty()

                            ? "현재 요청 가능한 보호자가 없습니다."

                            : "추가로 요청할 수 있는 보호자가 없습니다."
            );
        }
    }

    private void addGuardianCard(
            LinearLayout container,
            String name,
            int distance,
            String status,
            PickupRequestRepository.NearbyGuardian candidate
    ) {

        View card = activity.getLayoutInflater().inflate(

                R.layout.item_guardian,

                container,

                false
        );

        TextView initialView =
                card.findViewById(
                        R.id.text_guardian_initial
                );

        TextView nameView =
                card.findViewById(
                        R.id.text_guardian_name
                );

        TextView statusView =
                card.findViewById(
                        R.id.text_guardian_status
                );

        TextView distanceView =
                card.findViewById(
                        R.id.text_guardian_distance
                );

        TextView button =
                card.findViewById(
                        R.id.btnGuardianRequest
                );

        initialView.setText(initial(name));

        nameView.setText(name);

        statusView.setText("• " + status);

        String distanceText = distance >= 0
                ? "직선거리 약 " + distance + "m"
                : "거리 정보 없음";

        if (candidate != null) {

            String walkText = candidate.walk_min != null
                    ? candidate.walk_min + "분"
                    : "확인 불가";

            String driveText = candidate.drive_min != null
                    ? candidate.drive_min + "분"
                    : "확인 불가";

            distanceText += "\n도보 " + walkText
                    + " · 차량 " + driveText;
        }

        distanceView.setText(distanceText);

        if (candidate == null) {

            button.setText("요청 완료");

            button.setEnabled(false);

            button.setAlpha(0.5f);

        } else {

            button.setText(
                    busy ? "처리 중" : "요청 보내기"
            );

            boolean enabled = canSend(candidate);

            button.setEnabled(enabled);

            button.setAlpha(
                    enabled ? 1f : 0.5f
            );

            button.setOnClickListener(v ->
                    confirmSend(candidate)
            );
        }

        container.addView(card);
    }

    // ────────────────────────────────
    // 공통 UI 및 유틸리티
    // ────────────────────────────────

    private TextView text(int id) {

        return root.findViewById(id);
    }

    private void addMessage(
            LinearLayout container,
            String message
    ) {

        TextView view = new TextView(activity);

        view.setText(message);

        view.setTextColor(
                Color.parseColor("#888888")
        );

        view.setTextSize(13);

        view.setPadding(
                dp(12), dp(12), dp(12), dp(12)
        );

        container.addView(view);
    }

    private void setSectionText(
            int id,
            String title,
            String value
    ) {

        SpannableString content =
                new SpannableString(
                        title + "\n" + value
                );

        content.setSpan(

                new StyleSpan(Typeface.BOLD),

                0,

                title.length(),

                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        );

        text(id).setText(content);
    }

    private String getAgeText(Child child) {

        if (child == null
                || safe(child.birth_date).isEmpty()) {

            return "";
        }

        try {

            SimpleDateFormat formatter =
                    new SimpleDateFormat(
                            "yyyy-MM-dd",
                            Locale.KOREA
                    );

            formatter.setTimeZone(KST);
            formatter.setLenient(false);

            Calendar birthday =
                    Calendar.getInstance(KST);

            birthday.setTime(
                    formatter.parse(child.birth_date)
            );

            Calendar today =
                    Calendar.getInstance(KST);

            int age = today.get(Calendar.YEAR)

                    - birthday.get(Calendar.YEAR);

            if (today.get(Calendar.MONTH)
                    < birthday.get(Calendar.MONTH)

                    || (today.get(Calendar.MONTH)
                    == birthday.get(Calendar.MONTH)

                    && today.get(Calendar.DAY_OF_MONTH)
                    < birthday.get(Calendar.DAY_OF_MONTH))) {

                age--;
            }

            return age < 0
                    ? ""
                    : "만 " + age + "세";

        } catch (Exception e) {

            return "";
        }
    }

    private String safe(String value) {

        return value == null ? "" : value;
    }

    private String initial(String name) {

        String value = safe(name).trim();

        return value.isEmpty()

                ? "-"

                : value.substring(0, 1);
    }

    private String format(
            String pattern,
            Date date
    ) {

        SimpleDateFormat formatter =
                new SimpleDateFormat(
                        pattern,
                        Locale.KOREA
                );

        formatter.setTimeZone(KST);

        return formatter.format(date);
    }

    private int dp(float value) {

        return Math.round(

                value

                        * activity.getResources()
                        .getDisplayMetrics().density
        );
    }

    private void toast(String message) {

        if (!activity.isFinishing()
                && !activity.isDestroyed()) {

            Toast.makeText(

                    activity,

                    message,

                    Toast.LENGTH_LONG

            ).show();
        }
    }
}
