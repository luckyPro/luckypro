package com.david.wang.bluetooth;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.david.wang.device.DeviceModel;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 监听系统蓝牙中已连接的音频设备（A2DP / 耳机通话），按名称匹配到支持的型号。
 * 所有回调在主线程执行。
 */
public class ConnectedDeviceMonitor {

    public interface Listener {
        /** key 为已连接的型号，value 为对应的系统蓝牙设备。 */
        void onConnectedDevicesChanged(Map<DeviceModel, BluetoothDevice> connected);
    }

    private static final int[] PROFILES = {BluetoothProfile.A2DP, BluetoothProfile.HEADSET};

    private final Context context;
    private final Listener listener;
    @Nullable private final BluetoothAdapter adapter;
    private final Map<Integer, BluetoothProfile> proxies = new HashMap<>();
    private boolean started;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            refresh();
        }
    };

    public ConnectedDeviceMonitor(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        BluetoothManager manager = (BluetoothManager) this.context.getSystemService(Context.BLUETOOTH_SERVICE);
        this.adapter = manager != null ? manager.getAdapter() : null;
    }

    /** 当前系统版本下需要申请的运行时权限。 */
    public static String[] requiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return new String[]{Manifest.permission.BLUETOOTH_CONNECT};
        }
        return new String[0];
    }

    public static boolean hasPermission(Context context) {
        for (String p : requiredPermissions()) {
            if (ContextCompat.checkSelfPermission(context, p) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    public void start() {
        if (started) return;
        started = true;

        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        filter.addAction("android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED");
        filter.addAction("android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED");
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);

        if (adapter != null && hasPermission(context)) {
            for (int profile : PROFILES) {
                adapter.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
                    @Override
                    public void onServiceConnected(int p, BluetoothProfile proxy) {
                        if (!started) {
                            adapter.closeProfileProxy(p, proxy);
                            return;
                        }
                        proxies.put(p, proxy);
                        refresh();
                    }

                    @Override
                    public void onServiceDisconnected(int p) {
                        proxies.remove(p);
                        refresh();
                    }
                }, profile);
            }
        }
        refresh();
    }

    public void stop() {
        if (!started) return;
        started = false;
        context.unregisterReceiver(receiver);
        if (adapter != null) {
            for (Map.Entry<Integer, BluetoothProfile> e : proxies.entrySet()) {
                adapter.closeProfileProxy(e.getKey(), e.getValue());
            }
        }
        proxies.clear();
    }

    @SuppressLint("MissingPermission") // 已在 hasPermission 中检查
    private void refresh() {
        Map<DeviceModel, BluetoothDevice> result = new EnumMap<>(DeviceModel.class);
        if (adapter != null && adapter.isEnabled() && hasPermission(context)) {
            List<BluetoothDevice> devices = new ArrayList<>();
            for (BluetoothProfile proxy : proxies.values()) {
                devices.addAll(proxy.getConnectedDevices());
            }
            for (BluetoothDevice device : devices) {
                DeviceModel model = match(device.getName());
                if (model != null && !result.containsKey(model)) {
                    result.put(model, device);
                }
            }
        }
        listener.onConnectedDevicesChanged(result);
    }

    @Nullable
    static DeviceModel match(@Nullable String bluetoothName) {
        if (bluetoothName == null) return null;
        String name = bluetoothName.toLowerCase(Locale.ROOT);
        for (DeviceModel model : DeviceModel.values()) {
            if (model.matchesBluetoothName(name)) {
                return model;
            }
        }
        return null;
    }
}
