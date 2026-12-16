package com.david.wang.bluetooth;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.bluetooth.BluetoothLeAudio;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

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
 * 实时监听系统蓝牙中已连接的音频设备（A2DP / 耳机通话 / LE Audio），按名称匹配到支持的型号。
 * 结合系统广播与 AudioDeviceCallback，确保页面停留期间连接、断开或开关蓝牙都能立即更新。
 * 所有回调都在主线程执行。
 */
public class ConnectedDeviceMonitor {

    public interface Listener {
        /** key 为已连接的型号，value 为对应的系统蓝牙设备。 */
        void onConnectedDevicesChanged(Map<DeviceModel, BluetoothDevice> connected);
    }

    private static final long DELAYED_REFRESH_MS = 500L;

    private final Context context;
    private final Listener listener;
    @Nullable private final BluetoothAdapter adapter;
    @Nullable private final AudioManager audioManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<Integer, BluetoothProfile> proxies = new HashMap<>();
    private final Runnable delayedRefreshTask = this::refresh;
    private boolean started;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            String action = intent != null ? intent.getAction() : null;
            if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                if (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF) {
                    closeProxies();
                    refresh();
                    return;
                }
                if (state == BluetoothAdapter.STATE_ON) {
                    bindProxies();
                }
            }
            refreshWithFollowUp();
        }
    };

    private final AudioDeviceCallback audioDeviceCallback = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
            if (hasBluetoothAudioDevice(addedDevices)) {
                refreshWithFollowUp();
            }
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            if (hasBluetoothAudioDevice(removedDevices)) {
                refreshWithFollowUp();
            }
        }
    };

    public ConnectedDeviceMonitor(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        BluetoothManager manager = (BluetoothManager) this.context.getSystemService(Context.BLUETOOTH_SERVICE);
        this.adapter = manager != null ? manager.getAdapter() : null;
        this.audioManager = (AudioManager) this.context.getSystemService(Context.AUDIO_SERVICE);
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
        filter.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
        filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        filter.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        filter.addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            filter.addAction(BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED);
        }
        // 蓝牙广播来自系统 Bluetooth 进程，Android 13+ 必须使用 RECEIVER_EXPORTED 才能收到
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED);

        if (audioManager != null) {
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler);
        }

        bindProxies();
        refresh();
    }

    public void stop() {
        if (!started) return;
        started = false;
        mainHandler.removeCallbacks(delayedRefreshTask);
        context.unregisterReceiver(receiver);
        if (audioManager != null) {
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback);
        }
        closeProxies();
    }

    /** 主动刷新一次连接状态（例如从设置页或控制页返回时）。 */
    public void refreshNow() {
        if (!started) return;
        if (proxies.isEmpty()) {
            bindProxies();
        }
        refresh();
    }

    private int[] supportedProfiles() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return new int[]{
                    BluetoothProfile.A2DP,
                    BluetoothProfile.HEADSET,
                    BluetoothProfile.LE_AUDIO
            };
        }
        return new int[]{BluetoothProfile.A2DP, BluetoothProfile.HEADSET};
    }

    private void bindProxies() {
        if (adapter == null || !adapter.isEnabled() || !hasPermission(context)) return;
        for (int profile : supportedProfiles()) {
            if (proxies.containsKey(profile)) continue;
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

    private void closeProxies() {
        if (adapter != null) {
            for (Map.Entry<Integer, BluetoothProfile> e : proxies.entrySet()) {
                adapter.closeProfileProxy(e.getKey(), e.getValue());
            }
        }
        proxies.clear();
    }

    private void refreshWithFollowUp() {
        refresh();
        // 部分机型在 ACL 断开广播发出时，Profile 服务的连接列表会有几百毫秒延迟，补一次延迟刷新兜底
        mainHandler.removeCallbacks(delayedRefreshTask);
        mainHandler.postDelayed(delayedRefreshTask, DELAYED_REFRESH_MS);
    }

    private static boolean hasBluetoothAudioDevice(AudioDeviceInfo[] devices) {
        if (devices == null) return false;
        for (AudioDeviceInfo info : devices) {
            int type = info.getType();
            if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                    || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && (type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    || type == AudioDeviceInfo.TYPE_BLE_SPEAKER))) {
                return true;
            }
        }
        return false;
    }

    @SuppressLint("MissingPermission") // 已在 hasPermission 中检查
    private void refresh() {
        if (!started) return;
        Map<DeviceModel, BluetoothDevice> result = new EnumMap<>(DeviceModel.class);
        if (adapter != null && adapter.isEnabled() && hasPermission(context)) {
            List<BluetoothDevice> devices = new ArrayList<>();
            for (BluetoothProfile proxy : proxies.values()) {
                try {
                    devices.addAll(proxy.getConnectedDevices());
                } catch (RuntimeException ignored) {
                    // 蓝牙正在关闭或服务重启时可能抛出异常，忽略即可
                }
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
