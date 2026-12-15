package com.david.wang.control;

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
    public NoiseMode noiseMode;
    public int eqIndex = 0;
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
        s.noiseMode = noiseMode;
        s.eqIndex = eqIndex;
        s.toggles = Arrays.copyOf(toggles, toggles.length);
        return s;
    }
}
