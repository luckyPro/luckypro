package com.david.wang;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.david.wang.bluetooth.ConnectedDeviceMonitor;
import com.david.wang.device.DeviceModel;
import com.google.android.material.appbar.MaterialToolbar;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * 设备选择页：系统蓝牙已连接的耳机可点击，未连接的置灰。
 */
public class MainActivity extends AppCompatActivity implements ConnectedDeviceMonitor.Listener {

    private static final float DISABLED_ALPHA = 0.4f;
    private static final ColorMatrixColorFilter GRAYSCALE_FILTER = createGrayscaleFilter();

    private static ColorMatrixColorFilter createGrayscaleFilter() {
        ColorMatrix matrix = new ColorMatrix();
        matrix.setSaturation(0f);
        return new ColorMatrixColorFilter(matrix);
    }

    private final Map<DeviceModel, View> itemViews = new EnumMap<>(DeviceModel.class);
    private Map<DeviceModel, BluetoothDevice> connected = Collections.emptyMap();

    private TextView bluetoothHint;
    private ConnectedDeviceMonitor monitor;
    private boolean permissionRequested;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                // 拿到权限后需重新获取蓝牙 profile 代理
                monitor.stop();
                monitor.start();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        View scrollView = findViewById(R.id.scrollView);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootLayout), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            toolbar.setPadding(bars.left, bars.top, bars.right, 0);
            toolbar.getLayoutParams().height = getResources().getDimensionPixelSize(
                    androidx.appcompat.R.dimen.abc_action_bar_default_height_material) + bars.top;
            scrollView.setPadding(bars.left, 0, bars.right, bars.bottom);
            return insets;
        });

        bluetoothHint = findViewById(R.id.bluetoothHint);
        bluetoothHint.setOnClickListener(v -> onHintClicked());

        LinearLayout container = findViewById(R.id.deviceContainer);
        LayoutInflater inflater = getLayoutInflater();
        for (DeviceModel model : DeviceModel.values()) {
            View item = inflater.inflate(R.layout.item_device, container, false);
            ((ImageView) item.findViewById(R.id.deviceThumb)).setImageResource(model.thumbRes);
            ((TextView) item.findViewById(R.id.deviceBrand)).setText(model.brandRes);
            ((TextView) item.findViewById(R.id.deviceModel)).setText(model.modelRes);
            item.setOnClickListener(v -> openDevice(model));
            container.addView(item);
            itemViews.put(model, item);
        }

        monitor = new ConnectedDeviceMonitor(this, this);
        renderItems();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!ConnectedDeviceMonitor.hasPermission(this) && !permissionRequested) {
            permissionRequested = true;
            permissionLauncher.launch(ConnectedDeviceMonitor.requiredPermissions());
        }
        monitor.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        monitor.refreshNow();
    }

    @Override
    protected void onStop() {
        monitor.stop();
        super.onStop();
    }

    @Override
    public void onConnectedDevicesChanged(Map<DeviceModel, BluetoothDevice> connected) {
        this.connected = connected;
        renderItems();
    }

    private void renderItems() {
        for (Map.Entry<DeviceModel, View> e : itemViews.entrySet()) {
            boolean isConnected = connected.containsKey(e.getKey());
            View item = e.getValue();
            item.setEnabled(isConnected);
            item.setClickable(isConnected);
            item.findViewById(R.id.deviceContent).setAlpha(isConnected ? 1f : DISABLED_ALPHA);
            ImageView thumb = item.findViewById(R.id.deviceThumb);
            thumb.setColorFilter(isConnected ? null : GRAYSCALE_FILTER);
            ((TextView) item.findViewById(R.id.deviceStatus)).setText(
                    isConnected ? R.string.device_connected : R.string.device_not_connected);
        }
        renderHint();
    }

    private void renderHint() {
        int hint = 0;
        if (!ConnectedDeviceMonitor.hasPermission(this)) {
            hint = R.string.hint_bluetooth_permission;
        } else if (!isBluetoothEnabled()) {
            hint = R.string.hint_bluetooth_off;
        }
        if (hint == 0) {
            bluetoothHint.setVisibility(View.GONE);
        } else {
            bluetoothHint.setText(hint);
            bluetoothHint.setVisibility(View.VISIBLE);
        }
    }

    private boolean isBluetoothEnabled() {
        BluetoothManager manager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager != null ? manager.getAdapter() : null;
        return adapter != null && adapter.isEnabled();
    }

    private void onHintClicked() {
        if (!ConnectedDeviceMonitor.hasPermission(this)) {
            String[] perms = ConnectedDeviceMonitor.requiredPermissions();
            boolean canAsk = false;
            for (String p : perms) {
                canAsk |= ActivityCompat.shouldShowRequestPermissionRationale(this, p);
            }
            if (canAsk) {
                permissionLauncher.launch(perms);
            } else {
                // 用户已拒绝且不再询问，跳到应用设置页手动授权
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null)));
            }
        } else {
            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        }
    }

    private void openDevice(DeviceModel model) {
        BluetoothDevice device = connected.get(model);
        if (device == null) return;
        startActivity(DeviceControlActivity.newIntent(this, model, device.getAddress()));
    }
}
