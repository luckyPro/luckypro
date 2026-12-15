package com.david.wang;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;

import com.david.wang.control.ControllerFactory;
import com.david.wang.control.DeviceState;
import com.david.wang.control.HeadphoneController;
import com.david.wang.device.BatteryType;
import com.david.wang.device.DeviceModel;
import com.david.wang.device.NoiseMode;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.ArrayList;
import java.util.List;

/**
 * 耳机控制页。根据 {@link DeviceModel} 的功能配置生成界面。
 */
public class DeviceControlActivity extends AppCompatActivity implements HeadphoneController.Listener {

    private static final String EXTRA_DEVICE = "extra_device";
    private static final String EXTRA_ADDRESS = "extra_address";

    public static Intent newIntent(Context context, DeviceModel model, String bluetoothAddress) {
        return new Intent(context, DeviceControlActivity.class)
                .putExtra(EXTRA_DEVICE, model.name())
                .putExtra(EXTRA_ADDRESS, bluetoothAddress);
    }

    private DeviceModel model;
    private HeadphoneController controller;

    private TextView statusText;
    private final List<BatteryRow> batteryRows = new ArrayList<>();
    private final List<Chip> noiseChips = new ArrayList<>();
    private final List<Chip> eqChips = new ArrayList<>();
    private final List<SwitchMaterial> toggleSwitches = new ArrayList<>();

    /** 用状态刷新界面时为 true，避免把刷新当成用户操作再发回耳机。 */
    private boolean updatingUi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        model = parseModel(getIntent());
        if (model == null) {
            finish();
            return;
        }

        setContentView(R.layout.activity_device_control);

        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle(model.modelRes);
            actionBar.setDisplayHomeAsUpEnabled(true);
        }

        ((TextView) findViewById(R.id.brandText)).setText(model.brandRes);
        ((TextView) findViewById(R.id.modelText)).setText(model.modelRes);
        statusText = findViewById(R.id.statusText);

        LayoutInflater inflater = getLayoutInflater();
        setupBattery(inflater);
        setupNoiseModes(inflater);
        setupEq(inflater);
        String[] toggleLabels = getResources().getStringArray(model.togglesRes);
        setupToggles(inflater, toggleLabels);

        controller = ControllerFactory.create(model, toggleLabels.length);
        controller.connect(this);
    }

    @Override
    protected void onDestroy() {
        if (controller != null) {
            controller.disconnect();
        }
        super.onDestroy();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private static DeviceModel parseModel(Intent intent) {
        String name = intent.getStringExtra(EXTRA_DEVICE);
        if (name == null) {
            return null;
        }
        try {
            return DeviceModel.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- 界面构建

    private void setupBattery(LayoutInflater inflater) {
        LinearLayout container = findViewById(R.id.batteryContainer);
        if (model.batteryType == BatteryType.EARBUDS) {
            batteryRows.add(addBatteryRow(inflater, container, R.string.battery_left));
            batteryRows.add(addBatteryRow(inflater, container, R.string.battery_right));
            batteryRows.add(addBatteryRow(inflater, container, R.string.battery_case));
        } else {
            batteryRows.add(addBatteryRow(inflater, container, R.string.battery_main));
        }
    }

    private BatteryRow addBatteryRow(LayoutInflater inflater, LinearLayout container, int labelRes) {
        View row = inflater.inflate(R.layout.item_battery, container, false);
        ((TextView) row.findViewById(R.id.batteryLabel)).setText(labelRes);
        container.addView(row);
        return new BatteryRow(row.findViewById(R.id.batteryProgress), row.findViewById(R.id.batteryValue));
    }

    private void setupNoiseModes(LayoutInflater inflater) {
        if (model.noiseModes.length == 0) {
            findViewById(R.id.noiseCard).setVisibility(View.GONE);
            return;
        }
        ChipGroup group = findViewById(R.id.noiseGroup);
        for (NoiseMode mode : model.noiseModes) {
            Chip chip = addChoiceChip(inflater, group, getString(mode.labelRes));
            chip.setOnClickListener(v -> {
                if (!updatingUi) controller.setNoiseMode(mode);
            });
            noiseChips.add(chip);
        }
    }

    private void setupEq(LayoutInflater inflater) {
        String[] presets = getResources().getStringArray(model.eqPresetsRes);
        if (presets.length == 0) {
            findViewById(R.id.eqCard).setVisibility(View.GONE);
            return;
        }
        ChipGroup group = findViewById(R.id.eqGroup);
        for (int i = 0; i < presets.length; i++) {
            final int index = i;
            Chip chip = addChoiceChip(inflater, group, presets[i]);
            chip.setOnClickListener(v -> {
                if (!updatingUi) controller.setEqPreset(index);
            });
            eqChips.add(chip);
        }
    }

    private void setupToggles(LayoutInflater inflater, String[] labels) {
        if (labels.length == 0) {
            findViewById(R.id.toggleCard).setVisibility(View.GONE);
            return;
        }
        LinearLayout container = findViewById(R.id.toggleContainer);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            SwitchMaterial sw = (SwitchMaterial) inflater.inflate(R.layout.item_toggle, container, false);
            sw.setText(labels[i]);
            sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!updatingUi) controller.setToggle(index, isChecked);
            });
            container.addView(sw);
            toggleSwitches.add(sw);
        }
    }

    private Chip addChoiceChip(LayoutInflater inflater, ChipGroup group, String text) {
        Chip chip = (Chip) inflater.inflate(R.layout.item_choice_chip, group, false);
        chip.setId(View.generateViewId());
        chip.setText(text);
        group.addView(chip);
        return chip;
    }

    // ---------------------------------------------------------------- 状态刷新

    @Override
    public void onStateChanged(DeviceState state) {
        updatingUi = true;
        try {
            boolean connected = state.connection == DeviceState.Connection.CONNECTED;
            statusText.setText(statusLabel(state.connection));

            renderBattery(state);

            for (int i = 0; i < noiseChips.size(); i++) {
                Chip chip = noiseChips.get(i);
                chip.setEnabled(connected);
                chip.setChecked(model.noiseModes[i] == state.noiseMode);
            }
            for (int i = 0; i < eqChips.size(); i++) {
                Chip chip = eqChips.get(i);
                chip.setEnabled(connected);
                chip.setChecked(i == state.eqIndex);
            }
            for (int i = 0; i < toggleSwitches.size(); i++) {
                SwitchMaterial sw = toggleSwitches.get(i);
                sw.setEnabled(connected);
                sw.setChecked(i < state.toggles.length && state.toggles[i]);
            }
        } finally {
            updatingUi = false;
        }
    }

    private void renderBattery(DeviceState state) {
        if (model.batteryType == BatteryType.EARBUDS) {
            batteryRows.get(0).bind(state.batteryLeft);
            batteryRows.get(1).bind(state.batteryRight);
            batteryRows.get(2).bind(state.batteryCase);
        } else {
            batteryRows.get(0).bind(state.batteryMain);
        }
    }

    private int statusLabel(DeviceState.Connection connection) {
        switch (connection) {
            case CONNECTED:
                return R.string.status_connected;
            case CONNECTING:
                return R.string.status_connecting;
            default:
                return R.string.status_disconnected;
        }
    }

    private static final class BatteryRow {
        final LinearProgressIndicator progress;
        final TextView value;

        BatteryRow(LinearProgressIndicator progress, TextView value) {
            this.progress = progress;
            this.value = value;
        }

        void bind(int level) {
            if (level < 0) {
                progress.setProgress(0);
                value.setText("--");
            } else {
                progress.setProgress(level);
                value.setText(level + "%");
            }
        }
    }
}
