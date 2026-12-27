package com.truckpad.v1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.hardware.*;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.view.*;
import android.widget.EditText;

public class MainActivity extends Activity implements SensorEventListener {
    private PadView view;
    private Link link;
    private SensorManager sensors;
    private WifiManager.WifiLock wifiLock;
    private SharedPreferences prefs;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("truckpad", MODE_PRIVATE);
        link = new Link();
        link.manualHost = prefs.getString("host", "");
        view = new PadView(this, link, prefs);
        setContentView(view);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (wm != null) wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "truckpad");
        applyOrientation();
    }

    /** 0 = either landscape, 1 = locked landscape, 2 = locked reverse landscape. */
    void applyOrientation() {
        int mode = prefs.getInt("orient", 1);
        setRequestedOrientation(mode == 1 ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : mode == 2 ? ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    void askHost() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(link.manualHost);
        input.setHint("e.g. 192.168.0.105 (empty = automatic)");
        new AlertDialog.Builder(this).setTitle("PC address").setView(input)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        link.manualHost = input.getText().toString().trim();
                        prefs.edit().putString("host", link.manualHost).apply();
                        view.invalidate();
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    @Override public void onBackPressed() {
        if (!view.leaveScreen()) super.onBackPressed();
    }

    @Override protected void onResume() {
        super.onResume();
        Sensor a = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (a != null) sensors.registerListener(this, a, SensorManager.SENSOR_DELAY_GAME);
        if (wifiLock != null) wifiLock.acquire();
        link.start();
        view.resume();
        immersive();
    }

    @Override protected void onPause() {
        sensors.unregisterListener(this);
        view.pause();
        link.stop();
        if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) immersive(); else view.releaseAll();
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    public void onSensorChanged(SensorEvent e) {
        int r = getWindowManager().getDefaultDisplay().getRotation();
        float x = e.values[0], y = e.values[1];
        if (r == Surface.ROTATION_270) view.tilt(-x, -y);
        else if (r == Surface.ROTATION_90) view.tilt(x, y);
    }

    public void onAccuracyChanged(Sensor s, int a) { }
}
