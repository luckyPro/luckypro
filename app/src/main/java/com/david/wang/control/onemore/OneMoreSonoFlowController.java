package com.david.wang.control.onemore;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;

import com.david.wang.control.DeviceState;
import com.david.wang.control.HeadphoneController;
import com.david.wang.device.NoiseMode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 1MORE SonoFlow (HC905) 真实蓝牙 SPP 控制器。
 * 支持：实时电量、固件版本、聆听模式（降噪/通透/关闭）、12 种预设音效、10 段自定义 EQ、LDAC 开关。
 */
public class OneMoreSonoFlowController implements HeadphoneController {

    private static final String TAG = "OneMoreSonoFlow";
    private static final int PRESET_EQ_COUNT = 12;
    private static final long POST_CONNECT_DELAY_MS = 300L;
    private static final long INIT_CMD_INTERVAL_MS = 200L;
    private static final long BATTERY_POLL_INTERVAL_MS = 30_000L;

    private final Context context;
    @Nullable private final String address;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final OneMoreProtocol protocol = new OneMoreProtocol();
    private final DeviceState state;

    private ExecutorService ioExecutor;
    private Thread readThread;
    private volatile BluetoothSocket socket;
    private volatile OutputStream outputStream;
    private volatile boolean closed;
    @Nullable private volatile Listener listener;

    private volatile NoiseMode pendingNoiseMode;
    private volatile Boolean pendingLdac;
    private volatile Integer pendingEqIndex;
    private volatile int[] pendingCustomEq;

    private final Runnable batteryPollTask = new Runnable() {
        @Override
        public void run() {
            if (closed || socket == null) return;
            sendAsync(protocol.buildGetBattery());
            mainHandler.postDelayed(this, BATTERY_POLL_INTERVAL_MS);
        }
    };

    public OneMoreSonoFlowController(Context context, @Nullable String bluetoothAddress, int toggleCount) {
        this.context = context.getApplicationContext();
        this.address = bluetoothAddress;
        this.state = new DeviceState(toggleCount);
    }

    @SuppressLint("MissingPermission")
    @Override
    public void connect(Listener listener) {
        this.listener = listener;
        this.closed = false;
        updateState(s -> s.connection = DeviceState.Connection.CONNECTING);

        ioExecutor = Executors.newSingleThreadExecutor();
        ioExecutor.execute(() -> {
            try {
                BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
                BluetoothAdapter adapter = manager != null ? manager.getAdapter() : null;
                if (adapter == null || !adapter.isEnabled() || address == null) {
                    updateState(s -> s.connection = DeviceState.Connection.DISCONNECTED);
                    return;
                }
                BluetoothDevice device = adapter.getRemoteDevice(address);
                BluetoothSocket s = device.createRfcommSocketToServiceRecord(OneMoreProtocol.SPP_UUID);
                try {
                    s.connect();
                } catch (IOException primaryError) {
                    closeQuietly(s);
                    s = device.createInsecureRfcommSocketToServiceRecord(OneMoreProtocol.SPP_UUID);
                    s.connect();
                }
                if (closed) {
                    closeQuietly(s);
                    return;
                }
                socket = s;
                outputStream = s.getOutputStream();
                startReader(s.getInputStream());
                updateState(st -> st.connection = DeviceState.Connection.CONNECTED);

                // 等待通道稳定后，按官方顺序握手并拉取当前状态
                sleepQuietly(POST_CONNECT_DELAY_MS);
                writeSync(protocol.buildHandshake());
                sleepQuietly(INIT_CMD_INTERVAL_MS);
                writeSync(protocol.buildGetBattery());
                sleepQuietly(INIT_CMD_INTERVAL_MS);
                writeSync(protocol.buildGetAnc());
                sleepQuietly(INIT_CMD_INTERVAL_MS);
                writeSync(protocol.buildGetLdac());
                sleepQuietly(INIT_CMD_INTERVAL_MS);
                writeSync(protocol.buildGetPresetEq());
                sleepQuietly(INIT_CMD_INTERVAL_MS);
                writeSync(protocol.buildGetCustomEq());

                mainHandler.postDelayed(batteryPollTask, BATTERY_POLL_INTERVAL_MS);
            } catch (Exception e) {
                Log.w(TAG, "SPP connect failed", e);
                updateState(st -> st.connection = DeviceState.Connection.DISCONNECTED);
            }
        });
    }

    @Override
    public void disconnect() {
        closed = true;
        listener = null;
        mainHandler.removeCallbacks(batteryPollTask);
        closeQuietly(socket);
        socket = null;
        outputStream = null;
        if (readThread != null) {
            readThread.interrupt();
            readThread = null;
        }
        if (ioExecutor != null) {
            ioExecutor.shutdownNow();
            ioExecutor = null;
        }
    }

    @Override
    public void setNoiseMode(NoiseMode mode) {
        pendingNoiseMode = mode;
        updateState(s -> s.noiseMode = mode);
        sendAsync(protocol.buildSetAnc(mode));
    }

    @Override
    public void setEqPreset(int index) {
        if (index < 0 || index >= PRESET_EQ_COUNT) return;
        pendingEqIndex = index;
        updateState(s -> {
            s.eqIndex = index;
            s.customEqActive = false;
        });
        sendAsync(protocol.buildSetPresetEq(index));
    }

    @Override
    public void setCustomEq(int[] steps) {
        if (steps == null || steps.length < 10) return;
        int[] copy = Arrays.copyOf(steps, 10);
        pendingCustomEq = copy;
        updateState(s -> {
            s.customEqSteps = Arrays.copyOf(copy, 10);
            s.customEqActive = true;
            s.eqIndex = -1;
        });
        sendAsync(protocol.buildSetCustomEq(copy));
    }

    @Override
    public void setToggle(int index, boolean enabled) {
        if (index != 0) return;
        pendingLdac = enabled;
        updateState(s -> {
            if (s.toggles.length > 0) s.toggles[0] = enabled;
        });
        sendAsync(protocol.buildSetLdac(enabled));
    }

    private void sendAsync(byte[] packet) {
        ExecutorService exec = ioExecutor;
        if (exec == null || exec.isShutdown() || closed) return;
        exec.execute(() -> writeSync(packet));
    }

    private void writeSync(byte[] packet) {
        OutputStream out = outputStream;
        if (out == null || closed) return;
        try {
            Log.d(TAG, "TX: " + toHex(packet));
            out.write(packet);
            out.flush();
        } catch (IOException e) {
            Log.w(TAG, "SPP write failed", e);
            if (!closed) {
                updateState(s -> s.connection = DeviceState.Connection.DISCONNECTED);
            }
        }
    }

    private void startReader(InputStream in) {
        readThread = new Thread(() -> {
            byte[] buf = new byte[512];
            ByteArrayOutputStream acc = new ByteArrayOutputStream();
            while (!closed) {
                try {
                    int n = in.read(buf);
                    if (n < 0) break;
                    if (n == 0) continue;
                    Log.d(TAG, "RX raw(" + n + "): " + toHex(Arrays.copyOf(buf, n)));
                    acc.write(buf, 0, n);
                    byte[] remaining = drainFrames(acc.toByteArray());
                    acc.reset();
                    if (remaining.length > 0) {
                        acc.write(remaining);
                    }
                } catch (IOException e) {
                    break;
                }
            }
            if (!closed) {
                updateState(s -> s.connection = DeviceState.Connection.DISCONNECTED);
            }
        }, "OneMoreSppReader");
        readThread.start();
    }

    /**
     * 按 1MORE 官方 SPP 帧结构拆包（兼容不同帧头字节，不强校验 byte[0]/XOR，
     * 与官方 LEO_SPP_UTILS / c.a([B) 行为一致）。
     */
    private byte[] drainFrames(byte[] data) {
        int pos = 0;
        while (data.length - pos >= OneMoreProtocol.HEADER_LEN) {
            int b2 = data[pos + 2] & 0xFF;
            int cmd = data[pos + 3] & 0xFF;
            int payloadLen = ((data[pos + 4] & 0xFF) << 8) | (data[pos + 5] & 0xFF);

            // 1MORE 回包 byte[0] 可能与请求帧不同，按官方逻辑以 byte[2]==0x00 + 合法 cmd + 合理长度定界
            boolean looksValid = b2 == 0x00 && isKnownCmd(cmd) && payloadLen <= 256;
            if (!looksValid) {
                pos++;
                continue;
            }
            int totalLen = OneMoreProtocol.HEADER_LEN + payloadLen;
            if (data.length - pos < totalLen) {
                break; // 等待后续分包
            }
            byte[] payload = Arrays.copyOfRange(data, pos + OneMoreProtocol.HEADER_LEN, pos + totalLen);
            Log.d(TAG, String.format(Locale.US, "RX frame hdr=%02X %02X cmd=0x%02X len=%d payload=%s",
                    data[pos] & 0xFF, data[pos + 1] & 0xFF, cmd, payloadLen, toHex(payload)));
            handleFrame(cmd, payload);
            pos += totalLen;
        }
        return pos < data.length ? Arrays.copyOfRange(data, pos, data.length) : new byte[0];
    }

    private static boolean isKnownCmd(int cmd) {
        return cmd == OneMoreProtocol.CMD_HANDS
                || cmd == OneMoreProtocol.CMD_BATTERY
                || cmd == OneMoreProtocol.CMD_GET_REDUCTION
                || cmd == OneMoreProtocol.CMD_SET_REDUCTION
                || cmd == OneMoreProtocol.CMD_GET_LDAC
                || cmd == OneMoreProtocol.CMD_SET_LDAC
                || cmd == OneMoreProtocol.CMD_GET_EQ
                || cmd == OneMoreProtocol.CMD_SET_EQ
                || cmd == OneMoreProtocol.CMD_GET_CUSTOM_EQ
                || cmd == OneMoreProtocol.CMD_SET_CUSTOM_EQ;
    }

    private void handleFrame(int cmd, byte[] payload) {
        switch (cmd) {
            case OneMoreProtocol.CMD_BATTERY: {
                if (payload.length >= 5) {
                    int left = Math.min(100, payload[4] & 0xFF);
                    int right = payload.length >= 9 ? Math.min(100, payload[8] & 0xFF) : 0;
                    int main = left > 0 ? left : right;
                    String version = OneMoreProtocol.parseVersion(payload);
                    updateState(s -> {
                        if (main > 0) s.batteryMain = main;
                        if (version != null) s.firmwareVersion = version;
                    });
                }
                break;
            }
            case OneMoreProtocol.CMD_GET_REDUCTION: {
                if (payload.length >= 1) {
                    NoiseMode mode = OneMoreProtocol.fromAncByte(payload[0] & 0xFF);
                    updateState(s -> s.noiseMode = mode);
                }
                break;
            }
            case OneMoreProtocol.CMD_SET_REDUCTION: {
                if (payload.length >= 1 && payload[0] == 1 && pendingNoiseMode != null) {
                    NoiseMode confirmed = pendingNoiseMode;
                    updateState(s -> s.noiseMode = confirmed);
                }
                break;
            }
            case OneMoreProtocol.CMD_GET_LDAC: {
                if (payload.length >= 1) {
                    boolean ldac = (payload[0] & 0xFF) != 0;
                    updateState(s -> {
                        if (s.toggles.length > 0) s.toggles[0] = ldac;
                    });
                }
                break;
            }
            case OneMoreProtocol.CMD_SET_LDAC: {
                if (payload.length >= 1 && payload[0] == 1 && pendingLdac != null) {
                    boolean confirmed = pendingLdac;
                    updateState(s -> {
                        if (s.toggles.length > 0) s.toggles[0] = confirmed;
                    });
                }
                break;
            }
            case OneMoreProtocol.CMD_GET_EQ: {
                if (payload.length >= 1) {
                    int eq = payload[0] & 0xFF;
                    updateState(s -> {
                        if (eq >= 0 && eq < PRESET_EQ_COUNT) {
                            s.eqIndex = eq;
                            s.customEqActive = false;
                        } else {
                            s.eqIndex = -1;
                            s.customEqActive = true;
                        }
                    });
                }
                break;
            }
            case OneMoreProtocol.CMD_SET_EQ: {
                if (payload.length >= 1 && payload[0] == 1 && pendingEqIndex != null) {
                    int confirmed = pendingEqIndex;
                    updateState(s -> {
                        s.eqIndex = confirmed;
                        s.customEqActive = false;
                    });
                }
                break;
            }
            case OneMoreProtocol.CMD_GET_CUSTOM_EQ: {
                if (payload.length >= 70) {
                    int[] steps = OneMoreProtocol.parseCustomEqSteps(payload);
                    updateState(s -> s.customEqSteps = steps);
                }
                break;
            }
            case OneMoreProtocol.CMD_SET_CUSTOM_EQ: {
                if (payload.length >= 1 && payload[0] == 1 && pendingCustomEq != null) {
                    int[] confirmed = Arrays.copyOf(pendingCustomEq, 10);
                    updateState(s -> {
                        s.customEqSteps = confirmed;
                        s.customEqActive = true;
                        s.eqIndex = -1;
                    });
                }
                break;
            }
            default:
                break;
        }
    }

    private interface StateUpdater {
        void apply(DeviceState s);
    }

    private void updateState(StateUpdater updater) {
        final DeviceState snapshot;
        synchronized (state) {
            updater.apply(state);
            snapshot = state.copy();
        }
        mainHandler.post(() -> {
            Listener l = listener;
            if (l != null && !closed) {
                l.onStateChanged(snapshot);
            }
        });
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 3);
        for (int i = 0; i < bytes.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(String.format(Locale.US, "%02X", bytes[i] & 0xFF));
        }
        return sb.toString();
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private static void closeQuietly(@Nullable BluetoothSocket s) {
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }
}
