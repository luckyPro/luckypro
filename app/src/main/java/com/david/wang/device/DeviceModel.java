package com.david.wang.device;

import androidx.annotation.ArrayRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;

import com.david.wang.R;

/**
 * 支持的耳机型号及其控制页需要展示的功能。
 */
public enum DeviceModel {

    OPPO_ENCO_X3(
            R.string.brand_oppo,
            R.string.model_oppo_enco_x3,
            R.drawable.device_thumb_oppo_enco_x3,
            new String[]{"enco x3"},
            new String[0],
            BatteryType.EARBUDS,
            new NoiseMode[]{NoiseMode.ANC, NoiseMode.TRANSPARENCY, NoiseMode.OFF},
            R.array.eq_oppo_enco_x3,
            R.array.toggles_oppo_enco_x3),

    ONEMORE_SONOFLOW(
            R.string.brand_onemore,
            R.string.model_onemore_sonoflow,
            R.drawable.device_thumb_onemore_sonoflow,
            new String[]{"sonoflow"},
            new String[]{"pro", "se"},
            BatteryType.HEADSET,
            new NoiseMode[]{NoiseMode.ANC, NoiseMode.TRANSPARENCY, NoiseMode.OFF},
            R.array.eq_onemore_sonoflow,
            R.array.toggles_onemore_sonoflow),

    // 开放式耳机，没有主动降噪
    SOUNDCORE_AEROCLIP_2(
            R.string.brand_anker,
            R.string.model_anker_aeroclip2,
            R.drawable.device_thumb_anker_aeroclip2,
            new String[]{"aeroclip 2", "aeroclip2"},
            new String[]{"pro"},
            BatteryType.EARBUDS,
            new NoiseMode[0],
            R.array.eq_anker_aeroclip2,
            R.array.toggles_anker_aeroclip2);

    @StringRes public final int brandRes;
    @StringRes public final int modelRes;
    @DrawableRes public final int thumbRes;
    /** 蓝牙名称中包含任一关键字（小写）即视为该型号。 */
    private final String[] nameKeywords;
    /** 蓝牙名称中包含任一排除词（小写、按单词匹配）则不是该型号，用于区分 Pro / SE 等兄弟型号。 */
    private final String[] excludeWords;
    public final BatteryType batteryType;
    public final NoiseMode[] noiseModes;
    @ArrayRes public final int eqPresetsRes;
    @ArrayRes public final int togglesRes;

    DeviceModel(@StringRes int brandRes, @StringRes int modelRes, @DrawableRes int thumbRes,
                String[] nameKeywords, String[] excludeWords, BatteryType batteryType,
                NoiseMode[] noiseModes, @ArrayRes int eqPresetsRes, @ArrayRes int togglesRes) {
        this.brandRes = brandRes;
        this.modelRes = modelRes;
        this.thumbRes = thumbRes;
        this.nameKeywords = nameKeywords;
        this.excludeWords = excludeWords;
        this.batteryType = batteryType;
        this.noiseModes = noiseModes;
        this.eqPresetsRes = eqPresetsRes;
        this.togglesRes = togglesRes;
    }

    /** @param lowerCaseName 已转小写的蓝牙设备名 */
    public boolean matchesBluetoothName(String lowerCaseName) {
        boolean hit = false;
        for (String k : nameKeywords) {
            if (lowerCaseName.contains(k)) {
                hit = true;
                break;
            }
        }
        if (!hit) return false;
        for (String word : lowerCaseName.split("[^a-z0-9]+")) {
            for (String ex : excludeWords) {
                if (word.equals(ex)) return false;
            }
        }
        return true;
    }
}
