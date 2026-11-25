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
