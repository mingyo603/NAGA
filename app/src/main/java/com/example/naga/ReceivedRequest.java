package com.example.naga;


public class ReceivedRequest {

    public String id;

    public String guardianName;
    public String guardianInitial;

    public String childName;
    public String childInitial;

    public String pickupDateTime;
    public String pickupLocation;
    public String requestMessage;

    public String distanceText;
    public String expiryText;

    public boolean isNew;

    // 백엔드 모델과 연결할 검증용 데이터
    public String requesterUid;       // 요청한 보호자
    public String childId;            // 하원 대상 자녀
    public String targetUid;          // 요청을 받은 도우미
    public String guardianUid;        // 현재 하원 담당 보호자
    public String originalGuardianUid; // 수락 전 원래 담당자

    public String pickupDateKey;      // yyyy-MM-dd
    public long pickupTimeMillis;     // 실제 하원 날짜·시간

    public int pickupStatus;          // 하원 진행 상태
    public int requestStatus;         // 하원 요청 상태
    public int targetResponse;        // 도우미 응답 상태
    public String chatRoomId;         // 수락 후 생성된 채팅방 ID

    public ReceivedRequest(
            String id,
            String guardianName,
            String guardianInitial,
            String childName,
            String childInitial,
            String pickupDateTime,
            String pickupLocation,
            String requestMessage,
            String distanceText,
            String expiryText,
            boolean isNew
    ) {
        this.id = id;
        this.guardianName = guardianName;
        this.guardianInitial = guardianInitial;
        this.childName = childName;
        this.childInitial = childInitial;
        this.pickupDateTime = pickupDateTime;
        this.pickupLocation = pickupLocation;
        this.requestMessage = requestMessage;
        this.distanceText = distanceText;
        this.expiryText = expiryText;
        this.isNew = isNew;
    }
}
