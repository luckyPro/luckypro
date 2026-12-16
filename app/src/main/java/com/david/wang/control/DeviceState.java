package com.david.wang.control;

import androidx.annotation.Nullable;

import com.david.wang.device.NoiseMode;

import java.util.Arrays;

/**
 * 耳机当前状态快照。电量为 0~100，未知时为 -1。
 */
public class DeviceState {

    public enum Connection { DISCONNECTED, CONNECTING, CONNECTED }

    public Connection connection = Connection.DISCONNECTED;
    public int batteryLeft = -1;
    public int batteryRight = -1;
    public int batteryCase = -1;
    public int batteryMain = -1;
    @Nullable public String firmwareVersion;
    @Nullable public NoiseMode noiseMode;
    /** 当前预设 EQ 索引；自定义 EQ 激活时为 -1。 */
    public int eqIndex = 0;
    public boolean customEqActive = false;
    /** 10 段自定义 EQ 步进值（-6 ~ +6，对应 -3.0 dB ~ +3.0 dB，步长 0.5 dB）。 */
    public int[] customEqSteps = new int[10];
    public boolean[] toggles;

    public DeviceState(int toggleCount) {
        toggles = new boolean[toggleCount];
    }

    public DeviceState copy() {
        DeviceState s = new DeviceState(0);
        s.connection = connection;
        s.batteryLeft = batteryLeft;
        s.batteryRight = batteryRight;
        s.batteryCase = batteryCase;
        s.batteryMain = batteryMain;
        s.firmwareVersion = firmwareVersion;
        s.noiseMode = noiseMode;
        s.eqIndex = eqIndex;
        s.customEqActive = customEqActive;
        s.customEqSteps = Arrays.copyOf(customEqSteps, customEqSteps.length);
        s.toggles = Arrays.copyOf(toggles, toggles.length);
        return s;
    }
}
