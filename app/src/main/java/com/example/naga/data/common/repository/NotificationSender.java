package com.example.naga.data.common.repository;

import com.example.naga.data.common.model.NotiType;
import com.example.naga.data.common.model.RefType;
import com.google.android.gms.tasks.Task;

/**
 * 파트 A·B가 호출하는 알림 생성 함수의 "약속".
 * 구현은 파트 C의 data/noti/FirestoreNotificationSender.
 *   NotificationSender sender = new FirestoreNotificationSender(FirebaseFirestore.getInstance());
 *
 * 사용 예 (파트 B, 하원 요청 수락 후):
 *   notificationSender.send(requesterUid, NotiType.PICKUP_ACCEPTED,
 *           "하원 요청이 수락됐어요", "지우 엄마가 민준이를 데리러 가요",
 *           RefType.PICKUP, pickupId);
 */
public interface NotificationSender {

    /**
     * users/{toUid}/notifications 에 알림 문서를 추가한다.
     * 받는 사람의 설정과 상관없이 항상 저장한다.
     * (notification_settings는 받는 사람의 앱이 팝업·소리를 띄울지 정할 때만 쓴다.
     *  하원 요청을 받을지 말지는 users.accepts_requests로 정해지고, false인 사람은 애초에 요청 대상이 되지 않는다.)
     *
     * @param toUid   받는 사람 UID
     * @param type    알림 종류
     * @param title   제목 (1~128자)
     * @param body    본문 (null 가능)
     * @param refType 누르면 이동할 대상 종류 (null 가능)
     * @param refId   이동할 대상 문서 ID (refType이 null이면 null)
     */
    Task<Void> send(String toUid, NotiType type, String title, String body,
                    RefType refType, String refId);
}