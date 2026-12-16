package com.david.wang.control.onemore;

import androidx.annotation.Nullable;

import com.david.wang.device.NoiseMode;

import java.util.UUID;

/**
 * 1MORE SonoFlow (HC905) 经典蓝牙 SPP 私有协议编解码。
 *
 * 帧结构（大端序）：
 * [0]    0x11 帧头
 * [1]    0x01 HC905 标志位
 * [2..3] cmd (uint16 BE)
 * [4..5] payloadLen (uint16 BE)
 * [6..7] seq (uint16 BE, 递增)
 * [8]    checksum = XOR(byte[0..7])
 * [9..]  payload (payloadLen 字节)
 */
public final class OneMoreProtocol {

    public static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    public static final byte HEADER_MAGIC = 0x11;
    public static final byte HC905_FLAG = 0x01;
    public static final int HEADER_LEN = 9;

    public static final int CMD_HANDS = 0x4D;          // 握手
    public static final int CMD_BATTERY = 0x4E;        // 电量与固件版本
    public static final int CMD_SET_CUSTOM_EQ = 0x53;  // 设置 10 段自定义 EQ
    public static final int CMD_GET_CUSTOM_EQ = 0x54;  // 读取 10 段自定义 EQ
    public static final int CMD_SET_REDUCTION = 0x5E;  // 设置降噪模式
    public static final int CMD_GET_REDUCTION = 0x5F;  // 读取降噪模式
    public static final int CMD_SET_EQ = 0x69;         // 设置预设 EQ
    public static final int CMD_GET_EQ = 0x6A;         // 读取预设 EQ
    public static final int CMD_SET_LDAC = 0x6B;       // 1MORE 复用 GameMode 指令控制 LDAC（0x02 开 / 0x00 关）
    public static final int CMD_GET_LDAC = 0x6C;       // 读取 LDAC 状态（非 0 为开 / 0 为关）

    public static final byte ANC_OFF = 0x00;
    public static final byte ANC_STRONG = 0x01;
    public static final byte ANC_TRANSPARENCY = 0x03;

    /** HC905 (SonoFlow) 10 段自定义 EQ 专属参数表 */
    public static final int[] HC905_FREQS = {100, 229, 682, 1232, 2570, 3107, 4641, 6749, 9550, 14500};
    public static final int[] HC905_QS = {80, 80, 80, 90, 140, 140, 150, 180, 110, 60};
    public static final int[] HC905_TYPES = {1, 1, 1, 1, 1, 1, 1, 1, 1, 2};
    public static final int[] HC905_GAIN_OFFSETS = {-800, -600, 0, 0, -300, 0, 0, -520, -350, 100};

    private int seq = 0;

    private synchronized int nextSeq() {
        seq++;
        if (seq >= 0xFFFF) {
            seq = 0;
        }
        return seq;
    }

    public byte[] buildPacket(int cmd, @Nullable byte[] payload) {
        int len = payload != null ? payload.length : 0;
        byte[] packet = new byte[HEADER_LEN + len];
        int s = nextSeq();
        packet[0] = HEADER_MAGIC;
        packet[1] = HC905_FLAG;
        packet[2] = (byte) ((cmd >> 8) & 0xFF);
        packet[3] = (byte) (cmd & 0xFF);
        packet[4] = (byte) ((len >> 8) & 0xFF);
        packet[5] = (byte) (len & 0xFF);
        packet[6] = (byte) ((s >> 8) & 0xFF);
        packet[7] = (byte) (s & 0xFF);
        packet[8] = xor(packet, 0, 8);
        if (len > 0) {
            System.arraycopy(payload, 0, packet, HEADER_LEN, len);
        }
        return packet;
    }

    public byte[] buildHandshake() {
        return buildPacket(CMD_HANDS, new byte[]{0x01});
    }

    public byte[] buildGetBattery() {
        return buildPacket(CMD_BATTERY, null);
    }

    public byte[] buildGetAnc() {
        return buildPacket(CMD_GET_REDUCTION, null);
    }

    public byte[] buildSetAnc(NoiseMode mode) {
        return buildPacket(CMD_SET_REDUCTION, new byte[]{toAncByte(mode)});
    }

    public byte[] buildGetLdac() {
        return buildPacket(CMD_GET_LDAC, null);
    }

    public byte[] buildSetLdac(boolean enabled) {
        return buildPacket(CMD_SET_LDAC, new byte[]{(byte) (enabled ? 0x02 : 0x00)});
    }

    public byte[] buildGetPresetEq() {
        return buildPacket(CMD_GET_EQ, null);
    }

    public byte[] buildSetPresetEq(int index) {
        return buildPacket(CMD_SET_EQ, new byte[]{(byte) index});
    }

    public byte[] buildGetCustomEq() {
        byte[] payload = new byte[20];
        for (int i = 0; i < 10; i++) {
            int f = HC905_FREQS[i];
            payload[i * 2] = (byte) ((f >> 8) & 0xFF);
            payload[i * 2 + 1] = (byte) (f & 0xFF);
        }
        return buildPacket(CMD_GET_CUSTOM_EQ, payload);
    }

    /**
     * @param steps 10 段步进值，每段范围 -6 ~ +6（对应 -3.0 dB ~ +3.0 dB）
     */
    public byte[] buildSetCustomEq(int[] steps) {
        byte[] payload = new byte[70];
        for (int i = 0; i < 10; i++) {
            int step = (steps != null && i < steps.length) ? clampStep(steps[i]) : 0;
            int gainRaw = Math.round((step / 2.0f + 12.0f) * 100.0f) + HC905_GAIN_OFFSETS[i];
            int freq = HC905_FREQS[i];
            int q = HC905_QS[i];
            int off = i * 7;
            payload[off] = (byte) HC905_TYPES[i];
            payload[off + 1] = (byte) ((gainRaw >> 8) & 0xFF);
            payload[off + 2] = (byte) (gainRaw & 0xFF);
            payload[off + 3] = (byte) ((freq >> 8) & 0xFF);
            payload[off + 4] = (byte) (freq & 0xFF);
            payload[off + 5] = (byte) ((q >> 8) & 0xFF);
            payload[off + 6] = (byte) (q & 0xFF);
        }
        return buildPacket(CMD_SET_CUSTOM_EQ, payload);
    }

    public static int[] parseCustomEqSteps(byte[] payload) {
        int[] steps = new int[10];
        if (payload == null || payload.length < 70) return steps;
        for (int i = 0; i < 10; i++) {
            int off = i * 7;
            int gainRaw = ((payload[off + 1] & 0xFF) << 8) | (payload[off + 2] & 0xFF);
            int adjusted = gainRaw - HC905_GAIN_OFFSETS[i];
            steps[i] = clampStep((adjusted / 50) - 24);
        }
        return steps;
    }

    public static byte toAncByte(NoiseMode mode) {
        if (mode == NoiseMode.ANC) return ANC_STRONG;
        if (mode == NoiseMode.TRANSPARENCY) return ANC_TRANSPARENCY;
        return ANC_OFF;
    }

    public static NoiseMode fromAncByte(int value) {
        if (value == ANC_STRONG || value == 2 || value == 4) return NoiseMode.ANC;
        if (value == ANC_TRANSPARENCY) return NoiseMode.TRANSPARENCY;
        return NoiseMode.OFF;
    }

    /**
     * 解析 0x4E 返回的 3 字节固件版本（payload[1..3] 或 payload[1..4]），格式化为 "V x.y.z"。
     */
    @Nullable
    public static String parseVersion(byte[] payload) {
        if (payload == null || payload.length < 4) return null;
        int major = payload[1] & 0xFF;
        int minor = payload[2] & 0xFF;
        int patch = payload[3] & 0xFF;
        if (major == 0 && minor == 0 && patch == 0) return null;
        return "V " + major + "." + minor + "." + patch;
    }

    public static int clampStep(int step) {
        return Math.max(-6, Math.min(6, step));
    }

    public static byte xor(byte[] data, int offset, int length) {
        int result = 0;
        int end = Math.min(data.length, offset + length);
        for (int i = offset; i < end; i++) {
            result ^= (data[i] & 0xFF);
        }
        return (byte) (result & 0xFF);
    }
}
