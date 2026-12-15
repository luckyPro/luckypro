package com.david.wang.device;

import androidx.annotation.StringRes;

import com.david.wang.R;

public enum NoiseMode {
    ANC(R.string.noise_anc),
    TRANSPARENCY(R.string.noise_transparency),
    OFF(R.string.noise_off);

    @StringRes public final int labelRes;

    NoiseMode(@StringRes int labelRes) {
        this.labelRes = labelRes;
    }
}
