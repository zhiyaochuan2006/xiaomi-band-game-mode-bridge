# 小米手环 · 游戏模式联动（非小米手机）

让 **小米手环（如 Band 10 Pro）的原生游戏模式**在 **非小米/Redmi 手机**上随游戏自动开关。

> Xiaomi Smart Band native **Game Mode** auto on/off for **non-Xiaomi phones** (e.g. OPPO / vivo / Honor running ColorOS, OriginOS, MagicOS).
> Xiaomi Health only enables the Game Mode feature when a package named `com.xiaomi.joyose` with `versionCode >= 489` is installed. Joyose is a MIUI system component, so on other ROMs the feature never appears. This project ships a minimal stand-in app that passes that check **and** watches the foreground app to tell Xiaomi Health when to switch the band into / out of Game Mode.

---

## 效果 / What it does

| 场景 | 行为 |
|---|---|
| 打开王者荣耀（`com.tencent.tmgp.sgame`）满 3 秒 | 手环自动进入游戏模式 |
| 退出游戏 / 划掉后台满 5 秒 | 手环自动退出游戏模式 |
| 屏幕熄灭 | 检测完全暂停，零唤醒 |
| 屏幕点亮 | 每 3 秒检测一次（只读最近 2 分钟的前台事件） |

手环没有 ROOT、没有刷机、没有改动固件；**开关命令仍然由官方小米运动健康自己生成并下发**，本项目只负责"通知"它。

---

## 原理 / How it works

```
  ┌──────────────────────┐   ① getPackageInfo("com.xiaomi.joyose")   ┌────────────────────┐
  │  小米运动健康         │ ────────────────────────────────────────► │ 本 App（替身）      │
  │  com.mi.health       │            versionCode >= 489 ?           │ com.xiaomi.joyose  │
  └─────────┬────────────┘                                          └────────────────────┘
            │ ② 注册动态接收器
            │    action = com.xiaomi.joyose.forground_game
            ▼
  ┌──────────────────────┐   ③ sendBroadcast(isForeground=true/false)   ┌────────────────────┐
  │  本 App（检测器）     │ ───────────────────────────────────────────► │  小米运动健康       │
  │  UsageStatsManager   │        game_name = 游戏包名                   │  startGameMode()   │
  └──────────────────────┘                                             └─────────┬──────────┘
                                                                                │ ④ gameCmd (BLE)
                                                                                ▼
                                                                      ┌────────────────────┐
                                                                      │  小米手环           │
                                                                      └────────────────────┘
```

### 三个关键点（也是这个项目唯一有价值的部分）

1. **包可见性（Android 11+ 的坑）**
   `getPackageInfo("com.xiaomi.joyose")` 并不是装了就能查到。小米运动健康的 `AndroidManifest.xml` 里有：

   ```xml
   <queries>
       <intent><action android:name="android.intent.action.TTS_SERVICE"/></intent>
       <intent><action android:name="android.intent.action.MAIN"/></intent>
       <package android:name="com.mi.health"/>
       ...
   </queries>
   ```

   没有 `com.xiaomi.joyose`。所以在替身 App 里放一个**匹配 `action.MAIN` 的占位组件**，包才会进入小米运动健康的可见集合，`getPackageInfo` 才不会抛 `NameNotFoundException`：

   ```xml
   <activity android:name=".MainActivity" android:exported="true">
       <intent-filter>
           <action android:name="android.intent.action.MAIN" />
           <category android:name="android.intent.category.LAUNCHER" />
       </intent-filter>
   </activity>
   ```

2. **版本号门槛**
   小米运动健康的判定是 `getPackageInfo("com.xiaomi.joyose", 0).getLongVersionCode() >= 489`，没有任何签名 / UID / 权限校验。所以替身只要 `versionCode = 489` 即可。**不要随意调高**，避免官方哪天加按版本分支的逻辑。

3. **触发时机**
   小米运动健康只在**手环连接成功**的回调里 `initGameModeBroadcast()`，所以：
   - 装完 App 后必须让手环断开重连一次（或重启小米运动健康）；
   - 接收器才会注册上 `com.xiaomi.joyose.forground_game`。
   验证方法：`adb shell dumpsys activity broadcasts | findstr forground_game`

广播参数（缺一不可）：

```java
Intent i = new Intent("com.xiaomi.joyose.forground_game");
i.setPackage("com.mi.health");
i.putExtra("isForeground", true);            // true=开, false=关
i.putExtra("game_name", "com.tencent.tmgp.sgame");
i.putExtra("isRegister", false);
sendBroadcast(i);
```

---

## 前置条件 / Requirements

- 安卓 8.0+（`minSdk 23`）
- 已安装并登录**小米运动健康**（`com.mi.health`），手环已配对
- 小米运动健康里：设备 → 手环 → **游戏模式** 开关打开，并把游戏加进列表
  （这个菜单只有在替身 App 装好之后才会出现）
- 编译环境：JDK 17+、Android build-tools（aapt2 / d8 / zipalign / apksigner）、`android.jar`、Python 3

### 已验证环境 / Tested setup

- 手机：OPPO Find X8
- 系统：ColorOS 17 / Android 15
- 小米运动健康：3.59.1（`com.mi.health`）
- 手环：小米手环 10 Pro
- 游戏：王者荣耀（`com.tencent.tmgp.sgame`）

项目作者已在上述环境完成真机验证；其他系统版本、App 版本、手环型号或固件版本不保证可用。

## 编译 / Build

```powershell
# 默认会在 D:\Tools\jdk21 与 D:\Tools\android-build-tools 下自动找工具链
./build.ps1

# 或显式指定
./build.ps1 -JdkHome "C:\Program Files\Eclipse Adoptium\jdk-21" `
            -BuildTools "$env:LOCALAPPDATA\Android\Sdk\build-tools\34.0.0" `
            -AndroidJar "$env:LOCALAPPDATA\Android\Sdk\platforms\android-34\android.jar"
```

产物：`out/game-bridge-489.apk`（约 17 KB）。

首次构建且未提供密码时，脚本会生成随机签名密码，并将签名材料保存在本地：

- `joyose.keystore`：签名私钥；
- `joyose.keystore.password`：对应的随机密码。

这两个文件已被 `.gitignore` 排除，**不要上传或公开**。后续覆盖升级必须沿用同一签名，请同时妥善保存这两个文件。也可以每次通过 `-KeystorePassword` 参数或 `JOYOSE_KEYSTORE_PASSWORD` 环境变量提供密码；已有 keystore 但缺少密码时，脚本会停止并提示，不会擅自更换签名。

> 注意：源码中**不能出现匿名类 / 内部类**。因为 `javac 21 + d8 8.2.2` 对 `InnerClasses` 属性（`inner_name_index = 0`）会抛 NPE。本仓库已把类全部拆成顶层类。

## 安装 / Install

```bash
adb install -r out/game-bridge-489.apk

# 授予"使用情况访问权限"（也可在 设置 → 特殊权限 里手动给）
adb shell appops set com.xiaomi.joyose GET_USAGE_STATS allow

# 加入 Doze 白名单，减少被杀
adb shell cmd deviceidle whitelist +com.xiaomi.joyose
```

然后：

1. 打开一次「游戏模式联动」App（会自动启动前台服务）
2. 系统设置 → 应用管理 → 游戏模式联动 → **允许自启动 / 允许后台活动**
3. 让手环断开重连一次（或强制停止并重开小米运动健康），让接收器注册
4. 打开游戏验证

## 已知限制 / Limitations

- 游戏包名写死在 `GameWatchService.GAME`，改成别的游戏需要改源码重编（欢迎提 PR 做成可配置列表）
- 依赖小米运动健康的**包名 + 版本号探测**这一实现细节，官方后续版本可能改动，改动后本项目失效
- 部分 ROM 的"应用双开 / 隐私空间"内的小米运动健康可能拿不到广播
- 小米运动健康的游戏模式菜单依赖手环上报的**能力位**，低端型号（不支持游戏模式的手环）即使装上也不会出现该菜单

## 免责声明 / Disclaimer

- 本项目与小米公司无关，不含任何小米官方代码或资源。
- 仅通过公开可观察的 Android 组件交互（包名探测 + 广播）实现互操作，不修改、不重打包任何官方应用。
- 自行为自己的设备承担使用风险；因系统 / 官方 App 更新导致功能失效不在保证范围内。

## License

MIT
