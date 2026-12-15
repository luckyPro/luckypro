package com.david.wang.control;

import android.os.Handler;
import android.os.Looper;

import com.david.wang.device.BatteryType;
import com.david.wang.device.DeviceModel;
import com.david.wang.device.NoiseMode;

/**
 * 模拟实现：不连接真实耳机，用于先跑通界面。
 * 接入真实协议后，在 {@link ControllerFactory} 中替换成对应实现即可。
 */
public class MockHeadphoneController implements HeadphoneController {

    private static final long CONNECT_DELAY_MS = 800;
    private static final long ACK_DELAY_MS = 150;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DeviceModel model;
    private final DeviceState state;
    private Listener listener;

    public MockHeadphoneController(DeviceModel model, int toggleCount) {
        this.model = model;
        this.state = new DeviceState(toggleCount);
    }

    @Override
    public void connect(Listener listener) {
        this.listener = listener;
        state.connection = DeviceState.Connection.CONNECTING;
        notifyNow();

        handler.postDelayed(() -> {
            state.connection = DeviceState.Connection.CONNECTED;
            if (model.batteryType == BatteryType.EARBUDS) {
                state.batteryLeft = 85;
                state.batteryRight = 80;
                state.batteryCase = 60;
            } else {
                state.batteryMain = 75;
            }
            state.noiseMode = model.noiseModes.length > 0 ? model.noiseModes[0] : null;
            state.eqIndex = 0;
            notifyNow();
        }, CONNECT_DELAY_MS);
    }

    @Override
    public void disconnect() {
        handler.removeCallbacksAndMessages(null);
        listener = null;
        state.connection = DeviceState.Connection.DISCONNECTED;
    }

    @Override
    public void setNoiseMode(NoiseMode mode) {
        state.noiseMode = mode;
        notifyLater();
    }

    @Override
    public void setEqPreset(int index) {
        state.eqIndex = index;
        notifyLater();
    }

    @Override
    public void setToggle(int index, boolean enabled) {
        if (index >= 0 && index < state.toggles.length) {
            state.toggles[index] = enabled;
        }
        notifyLater();
    }

    private void notifyLater() {
        handler.postDelayed(this::notifyNow, ACK_DELAY_MS);
    }

    private void notifyNow() {
        if (listener != null) {
            listener.onStateChanged(state.copy());
        }
    }
}
