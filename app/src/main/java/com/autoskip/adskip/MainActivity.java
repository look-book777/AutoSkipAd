package com.autoskip.adskip;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.widget.Button;
import android.widget.Switch;
import android.widget.TextView;

public class MainActivity extends Activity {
    private final Handler statusHandler = new Handler(Looper.getMainLooper());
    private final Runnable statusCheck = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            statusHandler.postDelayed(this, 1500L);
        }
    };
    private int shownStatus;
    private TextView statusView;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        prefs = getSharedPreferences(SkipAdService.PREFS, Context.MODE_PRIVATE);
        statusView = findViewById(R.id.status);
        Switch switchView = findViewById(R.id.switch_enabled);
        switchView.setChecked(prefs.getBoolean(SkipAdService.KEY_ENABLED, true));
        switchView.setOnCheckedChangeListener((buttonView, isChecked) ->
                prefs.edit().putBoolean(SkipAdService.KEY_ENABLED, isChecked).apply());
        Switch antiShakeView = findViewById(R.id.switch_anti_shake);
        antiShakeView.setChecked(prefs.getBoolean(SkipAdService.KEY_ANTI_SHAKE, false));
        antiShakeView.setOnCheckedChangeListener((buttonView, isChecked) ->
                prefs.edit().putBoolean(SkipAdService.KEY_ANTI_SHAKE, isChecked).apply());
        Button openButton = findViewById(R.id.btn_open);
        openButton.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        findViewById(R.id.btn_app_info).setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null));
            startActivity(intent);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        statusCheck.run();
    }

    @Override
    protected void onPause() {
        statusHandler.removeCallbacks(statusCheck);
        super.onPause();
    }

    private void refreshStatus() {
        int status = R.string.status_off;
        if (isServiceEnabled()) {
            status = SkipAdService.isConnected() ? R.string.status_on : R.string.status_disconnected;
        }
        if (status != shownStatus) {
            shownStatus = status;
            statusView.setText(status);
            statusView.setTextColor(getColor(status == R.string.status_on ? R.color.ok : R.color.warn));
        }
    }

    private boolean isServiceEnabled() {
        String enabledServices = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (TextUtils.isEmpty(enabledServices)) {
            return false;
        }
        ComponentName target = new ComponentName(this, SkipAdService.class);
        for (String item : enabledServices.split(":")) {
            ComponentName name = ComponentName.unflattenFromString(item);
            if (target.equals(name)) {
                return true;
            }
        }
        return false;
    }
}
