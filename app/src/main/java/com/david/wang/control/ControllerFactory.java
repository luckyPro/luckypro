package com.david.wang.control;

import android.content.Context;

import androidx.annotation.Nullable;

import com.david.wang.control.onemore.OneMoreSonoFlowController;
import com.david.wang.device.DeviceModel;

public final class ControllerFactory {

    private ControllerFactory() {
    }

    public static HeadphoneController create(Context context, DeviceModel model,
                                             @Nullable String bluetoothAddress, int toggleCount) {
        switch (model) {
            case ONEMORE_SONOFLOW:
                return new OneMoreSonoFlowController(context, bluetoothAddress, toggleCount);
            case OPPO_ENCO_X3:
            case SOUNDCORE_AEROCLIP_2:
            default:
                return new MockHeadphoneController(model, toggleCount);
        }
    }
}
