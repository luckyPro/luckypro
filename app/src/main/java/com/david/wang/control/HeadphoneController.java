package com.david.wang.control;

import com.david.wang.device.NoiseMode;

/**
 * 耳机控制接口。每个品牌/型号实现自己的蓝牙协议，界面只依赖这个接口。
 * 所有回调都在主线程执行。
 */
public interface HeadphoneController {

    interface Listener {
        void onStateChanged(DeviceState state);
    }

    void connect(Listener listener);

    void disconnect();

    void setNoiseMode(NoiseMode mode);

    void setEqPreset(int index);

    void setToggle(int index, boolean enabled);
}
