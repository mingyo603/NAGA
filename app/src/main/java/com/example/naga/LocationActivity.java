package com.example.naga;

import android.os.Bundle;
import android.widget.TextView;
import java.util.List;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

public class LocationActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_location);

        BottomTabNavigator.applySystemBars(
                findViewById(R.id.location_root)
        );

        BottomTabNavigator.setup(
                this,
                BottomTabNavigator.LOCATION
        );
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePickupProgress();
    }

    // 로컬 테스트 데이터로 하원 진행 현황 표시
    private void updatePickupProgress() {

        TextView childText =
                findViewById(R.id.text_location_child);

        TextView statusText =
                findViewById(R.id.text_location_status);

        TextView dateText =
                findViewById(R.id.text_location_datetime);

        TextView guideText =
                findViewById(R.id.text_location_guide);

        // 현재 사용자가 수락한 대리 하원 조회
        List<ReceivedRequest> acceptedRequests =
                ReceivedRequestStore.getAcceptedRequests();

        ReceivedRequest currentRequest = null;

        for (ReceivedRequest request : acceptedRequests) {

            if (DemoScenarioData.CURRENT_USER_UID.equals(
                    request.guardianUid)) {

                currentRequest = request;
                break;
            }
        }

        // 수락한 대리 하원 요청이 없는 경우
        if (currentRequest == null) {

            childText.setText("진행 중인 대리 하원이 없습니다.");
            statusText.setText("");
            dateText.setText("");
            guideText.setText(
                    "하원 요청을 수락하면 이곳에서 진행 상황을 확인할 수 있습니다."
            );
            return;
        }

        childText.setText(currentRequest.childName);
        dateText.setText(currentRequest.pickupDateTime);

        switch (currentRequest.pickupStatus) {

            case DemoScenarioData.PICKUP_WAITING:
                statusText.setText("하원 대기");
                guideText.setText(
                        "아직 하원 출발 전입니다.\n실시간 위치는 출발 이후 확인할 수 있습니다."
                );
                break;

            case DemoScenarioData.PICKUP_MOVING:
                statusText.setText("이동 중");
                guideText.setText(
                        "하원 담당자가 이동 중입니다.\n현재 위치는 백엔드 연동 후 표시됩니다."
                );
                break;

            case DemoScenarioData.PICKUP_HANDED_OVER:
                statusText.setText("인계 완료");
                guideText.setText(
                        "아동 인계가 완료되었습니다.\n귀가 예상 시간은 백엔드 연동 후 표시됩니다."
                );
                break;

            case DemoScenarioData.PICKUP_ARRIVED_HOME:
                statusText.setText("귀가 완료");
                guideText.setText(
                        "아동이 귀가를 완료했습니다."
                );
                break;

            case DemoScenarioData.PICKUP_ABSENT:
                statusText.setText("결석");
                guideText.setText(
                        "결석으로 하원이 진행되지 않습니다."
                );
                break;

            default:
                statusText.setText("상태 확인 필요");
                guideText.setText(
                        "하원 진행 상태를 확인할 수 없습니다."
                );
                break;
        }
    }

}
