# 耳机控制器（Headphone Controller）

一个轻量的 Android 应用，用来统一管理多品牌蓝牙耳机的降噪模式、音效和常用开关，不必为每个品牌单独装一个官方 App。

> **当前状态：界面与状态流已跑通，耳机通信为模拟实现（Mock）。** 控制页展示的电量、降噪、音效状态均为本地假数据，尚未与真实耳机通信。接入真实私有协议是下一步的主要工作。

---

## 功能

- **设备发现**：读取系统蓝牙中已连接的音频设备（A2DP / HEADSET），按设备名自动匹配到受支持的型号；未连接的型号在列表中置灰不可点。
- **按型号生成控制页**：界面不是写死的，而是由 `DeviceModel` 枚举里的配置项（电量形态、降噪模式、EQ 预设、开关项）动态组装，新增型号只需改枚举和资源。
- **电量展示**：真无线拆分为左耳 / 右耳 / 充电盒三条；头戴式为单条。未知电量显示 `--`。
- **降噪模式切换**：降噪 / 通透 / 关闭三态；开放式耳机无此模块，卡片自动隐藏。
- **音效与开关**：EQ 预设为单选 Chip，其余功能（游戏模式、双设备连接、LDAC 等）为开关列表。

## 已支持的型号

| 型号 | 品牌 | 形态 | 降噪 | EQ 预设数 | 开关项 |
|---|---|---|---|---|---|
| Enco X3 | OPPO | 真无线（三路电量） | 支持 | 4 | 3（游戏模式 / 双设备连接 / 佩戴检测） |
| SonoFlow | 1MORE 万魔 | 头戴（单路电量） | 支持 | 5 | 2（LDAC / 双设备连接） |
| AeroClip 2 | Anker Soundcore | 开放式真无线（三路电量） | 不支持 | 4 | 2（游戏模式 / 双设备连接） |

型号匹配规则是"蓝牙名称包含关键字即命中"，再用排除词区分兄弟型号（如带 `pro` / `se` 的变体会被排除，避免误判）。规则集中定义在 `DeviceModel.matchesBluetoothName()`。

## 技术栈

| 项 | 版本 / 说明 |
|---|---|
| 语言 | Java 11（无 Kotlin） |
| minSdk / targetSdk / compileSdk | 24 / 37 / 37 |
| AGP | 9.5.1 |
| Gradle | 9.6.0 |
| UI | AppCompat + Material Components（Chip、SwitchMaterial、LinearProgressIndicator、MaterialCardView） |
| 依赖 | 仅 `appcompat`、`material`，无第三方库 |
| 仓库 | 已配置阿里云 Maven 镜像（`settings.gradle.kts`） |

## 快速开始

环境要求：JDK 11 及以上、Android SDK 37。

```bash
git clone -b master https://github.com/luckyPro/luckypro.git
cd luckypro
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

安装并打开后，先在系统设置里连上一副受支持的耳机，回到应用即可看到对应型号变为可点击状态。

**权限说明**

- Android 12（API 31）及以上需要 `BLUETOOTH_CONNECT`（即"附近的设备"），用于查询已连接设备，首次进入会主动申请。
- Android 11 及以下沿用 `BLUETOOTH`，已在 Manifest 中用 `maxSdkVersion="30"` 限制。
- 用户拒绝且勾选"不再询问"后，点击顶部提示条会跳转到应用详情页手动授权。

## 架构

采用"接口 + 工厂"把界面和蓝牙协议彻底解耦：界面只认识 `HeadphoneController`，谁去实现它、用哪种协议，界面不关心。

```
MainActivity（设备选择）
   └─ ConnectedDeviceMonitor ──> BluetoothProfile 代理（A2DP / HEADSET）
        └─ 按名称匹配 ──> DeviceModel（型号配置）
              │
              ▼  点击已连接设备，携带型号名 + MAC 地址跳转
DeviceControlActivity（控制页，按 DeviceModel 动态构建）
   └─ ControllerFactory.create(model, toggleCount)
        └─ HeadphoneController（接口）
             └─ MockHeadphoneController（当前默认实现）
```

关键角色：

- **`HeadphoneController`**：控制能力契约——`connect` / `disconnect` / `setNoiseMode` / `setEqPreset` / `setToggle`，状态通过 `Listener.onStateChanged(DeviceState)` 回调，约定所有回调在主线程。
- **`ControllerFactory`**：按型号返回具体实现。目前所有分支都返回 `MockHeadphoneController`，并留有 `TODO 接入真实蓝牙协议后在这里分别返回对应实现`。这是唯一需要改动的接入点。
- **`DeviceState`**：状态快照（连接态、各路电量、降噪模式、EQ 索引、开关数组），不可变语义靠 `copy()` 传递，避免界面和控制器共享可变对象。
- **`ConnectedDeviceMonitor`**：注册 A2DP / HEADSET 的 `BluetoothProfile` 代理 + 监听 ACL 与 profile 连接状态广播，汇总已连接设备；`start()` / `stop()` 与 Activity 生命周期绑定，代理用完即关。
- **`DeviceModel`**：型号即配置。电量形态、降噪能力、EQ 与开关项都以资源 ID 形式挂在枚举上，界面据此决定渲染什么、隐藏哪张卡片。

一个值得注意的细节：`DeviceControlActivity` 里用 `updatingUi` 标志位区分"用户在操作"和"界面被状态刷新"，否则 `setChecked()` 会反向触发监听器，把状态又发回耳机，形成回环。

## 目录结构

```
luckypro/
├── app/src/main/
│   ├── java/com/david/wang/
│   │   ├── MainActivity.java            设备选择页
│   │   ├── DeviceControlActivity.java   控制页（按型号动态构建）
│   │   ├── bluetooth/
│   │   │   └── ConnectedDeviceMonitor.java   已连接耳机监听与型号匹配
│   │   ├── control/
│   │   │   ├── HeadphoneController.java  控制接口
│   │   │   ├── ControllerFactory.java    实现选择（接入真实协议的入口）
│   │   │   ├── MockHeadphoneController.java  模拟实现
│   │   │   └── DeviceState.java          状态快照
│   │   └── device/
│   │       ├── DeviceModel.java          型号与能力配置
│   │       ├── NoiseMode.java            降噪三态
│   │       └── BatteryType.java          电量形态（真无线 / 头戴）
│   ├── res/layout/                      activity_main、activity_device_control 及各 item 布局
│   ├── res/drawable-nodpi/              三款型号的缩略图
│   └── res/values/strings.xml           品牌、型号、EQ 预设、开关项文案
├── gradle/libs.versions.toml            版本目录
└── settings.gradle.kts                  仓库配置（阿里云镜像）
```

## 接入真实耳机协议

私有协议各品牌差异极大，但接入点已经收窄到一处：

1. 为每个型号（或每个品牌）写一个 `HeadphoneController` 实现，例如 `EncoX3Controller`、`SonoFlowController`。
2. 在 `ControllerFactory.create()` 的 `switch` 里把对应分支从 `MockHeadphoneController` 换成新实现。
3. 实现内部负责：GATT 连接与特征值读写、协议帧的组包与校验、通知回调解析成 `DeviceState`、断连重连。回调务必切回主线程，与接口约定保持一致。
4. 注意 `ControllerFactory.create()` 目前**没有接收 MAC 地址**，而 `DeviceControlActivity` 已经把它通过 Intent 传了进来。实现真实协议时需要把地址透传进工厂方法签名，这是接入时必须先改的一处。

## 已知限制

- 所有控制数据为模拟值，连接状态文案也明确标注了"模拟数据"。
- 依赖系统已建立的 A2DP / HEADSET 连接，App 自身不发起配对或 BLE 扫描；因此耳机未在系统层连接时无法使用。
- 电量无法从 A2DP / HFP 标准协议读取，必须走各家私有协议（通常是 BLE GATT 私有服务）。
- 型号识别依赖蓝牙名称关键字，用户自行改过设备名或被系统截断时会匹配失败。
- EQ 预设与开关项文案带"待按真实协议核对"注释，属于占位，实际支持的档位需逐个型号确认。
- 测试目录仅有 Android Studio 生成的模板用例，无实际业务测试。

## 路线图

- [ ] 接入第一款真实型号的私有协议（建议从 OPPO Enco X3 起步，资料相对多）
- [ ] `ControllerFactory` 增加 MAC 地址参数，支持同型号多设备
- [ ] 状态持久化：记住上次选择的降噪模式 / EQ
- [ ] 设备列表支持下拉刷新与手动重新扫描
- [ ] 补齐 `HeadphoneController` 的单元测试（协议帧组包/解析优先）