package com.david.wang;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.david.wang.control.ControllerFactory;
import com.david.wang.control.DeviceState;
import com.david.wang.control.HeadphoneController;
import com.david.wang.control.MockHeadphoneController;
import com.david.wang.control.onemore.CustomEqStorage;
import com.david.wang.device.BatteryType;
import com.david.wang.device.DeviceModel;
import com.david.wang.device.NoiseMode;
import com.david.wang.view.EqCurveSliderView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.ArrayList;
import java.util.Arrays;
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
    private TextView firmwareText;
    private final List<BatteryRow> batteryRows = new ArrayList<>();
    private final List<Chip> noiseChips = new ArrayList<>();
    private final List<Chip> eqChips = new ArrayList<>();
    private final List<SwitchMaterial> toggleSwitches = new ArrayList<>();

    // 1MORE SonoFlow 自定义 10 段 EQ
    private boolean supportsCustomEq;
    private ChipGroup eqModeGroup;
    private Chip chipEqPreset;
    private Chip chipEqCustom;
    private ChipGroup eqGroup;
    private View customEqPanel;
    private EqCurveSliderView eqCurveSlider;
    private ChipGroup customEqProfileGroup;
    private CustomEqStorage customEqStorage;
    private List<CustomEqStorage.Profile> customEqProfiles = new ArrayList<>();
    private int selectedCustomProfileIndex = 0;
    private boolean showingCustomTab = false;
    private boolean initialCustomEqSynced = false;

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
        String address = getIntent().getStringExtra(EXTRA_ADDRESS);

        setContentView(R.layout.activity_device_control);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        View scrollView = findViewById(R.id.scrollView);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootLayout), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            toolbar.setPadding(bars.left, bars.top, bars.right, 0);
            toolbar.getLayoutParams().height = getResources().getDimensionPixelSize(
                    androidx.appcompat.R.dimen.abc_action_bar_default_height_material) + bars.top;
            scrollView.setPadding(bars.left, 0, bars.right, bars.bottom);
            return insets;
        });

        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle(model.modelRes);
            actionBar.setDisplayHomeAsUpEnabled(true);
        }

        ((ImageView) findViewById(R.id.deviceImage)).setImageResource(model.thumbRes);
        ((TextView) findViewById(R.id.brandText)).setText(model.brandRes);
        ((TextView) findViewById(R.id.modelText)).setText(model.modelRes);
        statusText = findViewById(R.id.statusText);
        firmwareText = findViewById(R.id.firmwareText);

        LayoutInflater inflater = getLayoutInflater();
        setupBattery(inflater);
        setupNoiseModes(inflater);
        setupEq(inflater);
        String[] toggleLabels = getResources().getStringArray(model.togglesRes);
        setupToggles(inflater, toggleLabels);

        controller = ControllerFactory.create(this, model, address, toggleLabels.length);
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
        eqGroup = findViewById(R.id.eqGroup);
        if (presets.length == 0) {
            findViewById(R.id.eqCard).setVisibility(View.GONE);
            return;
        }
        for (int i = 0; i < presets.length; i++) {
            final int index = i;
            Chip chip = addChoiceChip(inflater, eqGroup, presets[i]);
            chip.setOnClickListener(v -> {
                if (!updatingUi) {
                    showingCustomTab = false;
                    controller.setEqPreset(index);
                }
            });
            eqChips.add(chip);
        }

        supportsCustomEq = (model == DeviceModel.ONEMORE_SONOFLOW);
        if (!supportsCustomEq) return;

        eqModeGroup = findViewById(R.id.eqModeGroup);
        chipEqPreset = findViewById(R.id.chipEqPreset);
        chipEqCustom = findViewById(R.id.chipEqCustom);
        customEqPanel = findViewById(R.id.customEqPanel);
        eqCurveSlider = findViewById(R.id.eqCurveSlider);
        customEqProfileGroup = findViewById(R.id.customEqProfileGroup);

        eqModeGroup.setVisibility(View.VISIBLE);
        customEqStorage = new CustomEqStorage(this);
        customEqProfiles = customEqStorage.loadProfiles();
        selectedCustomProfileIndex = customEqStorage.loadSelectedIndex(customEqProfiles.size());

        chipEqPreset.setOnClickListener(v -> {
            showingCustomTab = false;
            updateEqTabVisibility();
        });
        chipEqCustom.setOnClickListener(v -> {
            showingCustomTab = true;
            updateEqTabVisibility();
            if (!updatingUi) {
                CustomEqStorage.Profile active = customEqProfiles.get(selectedCustomProfileIndex);
                eqCurveSlider.setSteps(active.steps);
                controller.setCustomEq(active.steps);
            }
        });

        eqCurveSlider.setSteps(customEqProfiles.get(selectedCustomProfileIndex).steps);
        eqCurveSlider.setOnChangeListener((steps, fromUserFinal) -> {
            CustomEqStorage.Profile active = customEqProfiles.get(selectedCustomProfileIndex);
            active.steps = Arrays.copyOf(steps, 10);
            if (fromUserFinal) {
                customEqStorage.saveProfiles(customEqProfiles, selectedCustomProfileIndex);
                controller.setCustomEq(active.steps);
            }
        });

        findViewById(R.id.btnResetEq).setOnClickListener(v -> eqCurveSlider.resetFlat());
        findViewById(R.id.btnAddEqProfile).setOnClickListener(v -> addCustomEqProfile());
        renderCustomEqProfiles();
        updateEqTabVisibility();
    }

    private void addCustomEqProfile() {
        String name = "自定义" + (customEqProfiles.size() + 1);
        CustomEqStorage.Profile created = new CustomEqStorage.Profile(name, eqCurveSlider.getSteps());
        customEqProfiles.add(created);
        selectedCustomProfileIndex = customEqProfiles.size() - 1;
        customEqStorage.saveProfiles(customEqProfiles, selectedCustomProfileIndex);
        renderCustomEqProfiles();
        controller.setCustomEq(created.steps);
    }

    private void renderCustomEqProfiles() {
        if (customEqProfileGroup == null) return;
        customEqProfileGroup.removeAllViews();
        LayoutInflater inflater = getLayoutInflater();
        for (int i = 0; i < customEqProfiles.size(); i++) {
            final int idx = i;
            CustomEqStorage.Profile profile = customEqProfiles.get(i);
            Chip chip = addChoiceChip(inflater, customEqProfileGroup, profile.name);
            chip.setEnabled(true);
            chip.setChecked(i == selectedCustomProfileIndex);
            chip.setOnClickListener(v -> {
                selectedCustomProfileIndex = idx;
                customEqStorage.saveProfiles(customEqProfiles, selectedCustomProfileIndex);
                eqCurveSlider.setSteps(profile.steps);
                controller.setCustomEq(profile.steps);
            });
            chip.setOnLongClickListener(v -> {
                if (customEqProfiles.size() <= 1) {
                    Toast.makeText(this, "至少保留一个自定义方案", Toast.LENGTH_SHORT).show();
                    return true;
                }
                customEqProfiles.remove(idx);
                if (selectedCustomProfileIndex >= customEqProfiles.size()) {
                    selectedCustomProfileIndex = customEqProfiles.size() - 1;
                }
                customEqStorage.saveProfiles(customEqProfiles, selectedCustomProfileIndex);
                renderCustomEqProfiles();
                CustomEqStorage.Profile active = customEqProfiles.get(selectedCustomProfileIndex);
                eqCurveSlider.setSteps(active.steps);
                controller.setCustomEq(active.steps);
                return true;
            });
        }
    }

    private void updateEqTabVisibility() {
        if (!supportsCustomEq) return;
        eqGroup.setVisibility(showingCustomTab ? View.GONE : View.VISIBLE);
        customEqPanel.setVisibility(showingCustomTab ? View.VISIBLE : View.GONE);
        chipEqPreset.setChecked(!showingCustomTab);
        chipEqCustom.setChecked(showingCustomTab);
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
        if (model == DeviceModel.ONEMORE_SONOFLOW) {
            TextView note = findViewById(R.id.toggleNoteText);
            note.setText(R.string.ldac_warning);
            note.setVisibility(View.VISIBLE);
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

            if (state.firmwareVersion != null && !state.firmwareVersion.isEmpty()) {
                firmwareText.setText(getString(R.string.firmware_version_prefix) + state.firmwareVersion);
                firmwareText.setVisibility(View.VISIBLE);
            }

            renderBattery(state);

            for (int i = 0; i < noiseChips.size(); i++) {
                Chip chip = noiseChips.get(i);
                chip.setEnabled(connected);
                chip.setChecked(model.noiseModes[i] == state.noiseMode);
            }
            for (int i = 0; i < eqChips.size(); i++) {
                Chip chip = eqChips.get(i);
                chip.setEnabled(connected);
                chip.setChecked(!state.customEqActive && i == state.eqIndex);
            }
            if (supportsCustomEq) {
                eqCurveSlider.setEnabled(connected);
                chipEqPreset.setEnabled(connected);
                chipEqCustom.setEnabled(connected);
                if (!initialCustomEqSynced && connected && hasNonZero(state.customEqSteps)) {
                    initialCustomEqSynced = true;
                    eqCurveSlider.setSteps(state.customEqSteps);
                    customEqProfiles.get(selectedCustomProfileIndex).steps = Arrays.copyOf(state.customEqSteps, 10);
                }
                if (connected && state.customEqActive && !showingCustomTab) {
                    showingCustomTab = true;
                    updateEqTabVisibility();
                }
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

    private static boolean hasNonZero(int[] arr) {
        if (arr == null) return false;
        for (int v : arr) {
            if (v != 0) return true;
        }
        return false;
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
                return controller instanceof MockHeadphoneController
                        ? R.string.status_connected_mock
                        : R.string.status_connected;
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
