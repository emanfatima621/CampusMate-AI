package com.example.campusmateai;

import android.view.View;
import androidx.activity.ComponentActivity;

public class NavigationHelper {
    public static void setupBackButton(ComponentActivity activity) {
        View btnBack = activity.findViewById(R.id.btnBack);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> activity.getOnBackPressedDispatcher().onBackPressed());
        }
    }
}
