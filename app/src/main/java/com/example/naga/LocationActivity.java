package com.example.naga;

import android.os.Bundle;
import android.widget.TextView;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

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


        // 한국 시간 기준 오늘 0시
        Calendar today = Calendar.getInstance(
                TimeZone.getTimeZone("Asia/Seoul")
        );
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);

        long todayStartMillis = today.getTimeInMillis();

        ReceivedRequest currentRequest = null;

        for (ReceivedRequest request : acceptedRequests) {

            // 내가 담당하는 하원만 확인
            if (!DemoScenarioData.CURRENT_USER_UID.equals(
                    request.guardianUid)) {
                continue;
            }

            // 지난 날짜의 하원 제외
            if (request.pickupTimeMillis < todayStartMillis) {
                continue;
            }

            // 오늘 또는 가장 가까운 예정 하원 선택
            if (currentRequest == null
                    || request.pickupTimeMillis
                    < currentRequest.pickupTimeMillis) {

                currentRequest = request;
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
                        "아직 하원 출발 전입니다.\n출발하면 위치가 공유됩니다."
                );
                break;

            case DemoScenarioData.PICKUP_MOVING:
                statusText.setText("이동 중");
                guideText.setText(
                        "하원을 위해 이동 중입니다.\n현재 위치는 백엔드 연동 후 제공됩니다."
                );
                break;

            case DemoScenarioData.PICKUP_HANDED_OVER:
                statusText.setText("인계 완료");
                guideText.setText(
                        "아이 인계를 완료했습니다.\n귀가 완료 시 상태가 변경됩니다."
                );
                break;

            case DemoScenarioData.PICKUP_ARRIVED_HOME:
                statusText.setText("귀가 완료");
                guideText.setText(
                        "아이의 귀가가 완료되었습니다."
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
