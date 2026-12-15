package com.david.wang.control;

import com.david.wang.device.DeviceModel;

public final class ControllerFactory {

    private ControllerFactory() {
    }

    public static HeadphoneController create(DeviceModel model, int toggleCount) {
        switch (model) {
            // TODO 接入真实蓝牙协议后在这里分别返回对应实现
            case OPPO_ENCO_X3:
            case ONEMORE_SONOFLOW:
            case SOUNDCORE_AEROCLIP_2:
            default:
                return new MockHeadphoneController(model, toggleCount);
        }
    }
}
