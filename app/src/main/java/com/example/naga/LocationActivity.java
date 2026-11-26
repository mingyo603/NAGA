package com.example.naga;

import android.os.Bundle;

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
}
