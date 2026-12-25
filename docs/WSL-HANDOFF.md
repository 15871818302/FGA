# FGA 国服技能强化开发交接（WSL2）

在新电脑上，先拿到包含本次修改的 Git 提交，再配置 JDK 和 Android SDK。**只编译和跑单元测试时不需要手机、模拟器或 Android Studio。** 本文以 Windows、WSL2、Ubuntu 24.04 x86_64 和 Bash 为例。除标记为 PowerShell 的命令外，所有命令都在 WSL 中执行。

## 1. 在新机器上恢复项目

如果还没有 WSL，请在管理员 PowerShell 中运行以下命令，按提示重启并初始化 Ubuntu 用户。已有 WSL 时用 `wsl --list --verbose` 确认发行版的 VERSION 是 2。详见 [微软 WSL 安装指南](https://learn.microsoft.com/zh-cn/windows/wsl/install)。

```powershell
wsl --install -d Ubuntu-24.04
```

在 Ubuntu 中安装基础工具，源码放在 Linux 文件系统下。

```bash
sudo apt update
sudo apt install -y git curl ca-certificates unzip openjdk-21-jdk
mkdir -p "$HOME/ProjectCode"
cd "$HOME/ProjectCode"
```

以下两种获取源码的方式任选其一。**本地 commit 不会自动出现在远端。**

- 手头有交接包时，把 `FGA-wsl.bundle` 放到新机器的 WSL 用户主目录，再执行下面的命令。包内包含 master 的 Git 历史和本次提交，不含 SDK 和构建缓存。

  ```bash
  git clone --branch master "$HOME/FGA-wsl.bundle" FGA
  cd FGA
  git remote rename origin handoff
  ```

  以后要同步远端时，用 `git remote add origin <自己的仓库地址>` 添加原仓库。原机可用 `git remote get-url origin` 查看地址。核对分支后再决定是否推送。

- 如果本次提交已推送，直接从含本次修改的仓库克隆。把示例地址和分支换为实际值。

  ```bash
  git clone --branch master https://github.com/YOUR_ACCOUNT/FGA.git FGA
  cd FGA
  ```

在仓库根目录核对 `git log -1 --oneline` 和 `git status -sb`。若今后要重新生成交接包，在原机提交改动后执行 `git bundle create ../FGA-wsl.bundle master`。只打包已提交的内容，生成前请确认目标文件可以覆盖。

## 2. 配置 JDK 21 和 Android SDK

把下面三行加入新机器的 `~/.bashrc`，已有同名配置时更新原行即可。随后执行 `source ~/.bashrc`。非交互终端可能跳过 `.bashrc`，可在运行 Gradle 的同一终端直接执行三行。

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$HOME/.local/bin:$ANDROID_HOME/platform-tools:$PATH"
```

使用 [Google Android CLI 的 Linux x86_64 安装程序](https://developer.android.com/tools/agents/android-cli/download)。如果 `android --version` 已可用，跳过安装程序。按提示阅读并接受所需许可。

```bash
mkdir -p "$ANDROID_HOME"
curl -fsSL https://dl.google.com/android/cli/latest/linux_x86_64/install.sh -o "$HOME/android-cli-install.sh"
bash "$HOME/android-cli-install.sh"
android --version
android --sdk="$ANDROID_HOME" sdk install platform-tools
android --sdk="$ANDROID_HOME" sdk install platforms/android-37.1
android --sdk="$ANDROID_HOME" sdk install build-tools/36.0.0
```

核对环境。

```bash
java -version
javac -version
android --sdk="$ANDROID_HOME" sdk list
adb version
./gradlew --version
```

| 项目 | 交接时的配置 |
| --- | --- |
| JDK / Gradle | JDK 21，仓库的 Gradle Wrapper 9.9.4 |
| Android SDK | compileSdk 37.1（注意小版本），targetSdk 36，minSdk 24 |
| SDK 包 | `platforms/android-37.1`、`build-tools/36.0.0`、`platform-tools`（原机 37.0.3） |
| Debug 包 | `io.github.fate_grand_automata.test`，手机上显示 FGA (Test) |

版本变动以 [app 构建配置](../app/build.gradle.kts)、[Wrapper 配置](../gradle/wrapper/gradle-wrapper.properties) 和 [依赖指南](agents/dependencies.md) 为准。若出现 `SDK location not found`，检查当前终端的 `ANDROID_HOME`、`$ANDROID_HOME/platforms/android-37.1/android.jar` 和本机 `local.properties` 中的 `sdk.dir`。不要提交本机路径。

## 3. 编译与回归测试

在仓库根目录执行。首次构建需要联网，Wrapper 和 Gradle 会按需下载依赖。无需单独安装 Maven、Gradle、Kotlin 或下载整套 Maven 仓库。若下载失败，检查 Gradle 分发站、Google Maven、Maven Central、Gradle Plugin Portal 和 JitPack 的访问情况，仓库配置见 [settings.gradle.kts](../settings.gradle.kts)。

```bash
./gradlew :scripts:test --tests '*SkillLevelReaderTest' --tests '*SkillLevelParserTest'
./gradlew :scripts:test spotlessCheck :app:assembleDebug
```

- 修改 Kotlin 后先运行 `./gradlew spotlessApply`，检查 `git diff` 后再跑上述验证。
- APK 在 `app/build/outputs/apk/debug/app-debug.apk`。单元测试报告在 `scripts/build/reports/tests/test/index.html`。
- 只有对应任务的依赖已经缓存后，才可加 `--offline`。Git 交接包单独使用无法在空白环境离线构建。

## 4. 连接真机

### USB 调试

手机开启开发者选项和 USB 调试，使用能传数据的线。保持 WSL 终端打开，按 [微软 USB 直通指南](https://learn.microsoft.com/zh-cn/windows/wsl/connect-usb) 操作。先在管理员 PowerShell 安装 usbipd-win，已安装可跳过。

```powershell
winget install --interactive --exact dorssel.usbipd-win
```

重新打开管理员 PowerShell，运行 `usbipd list`，找到手机的 BUSID。把下面的 `4-4` 换成实际值。首次共享需要管理员权限，拔插后通常只需重新确认 BUSID 并执行 attach。

```powershell
usbipd bind --busid 4-4
usbipd attach --wsl --busid 4-4
```

在 WSL 运行 `adb devices -l`，解锁手机并允许这台电脑调试。若显示 `no permissions`，检查 Ubuntu 的 `plugdev` 用户组与 udev 规则，参见 [Android 真机调试](https://developer.android.com/studio/run/device?hl=zh-cn)。用完后可在 PowerShell 运行 `usbipd detach --busid 4-4` 交还 Windows。

### Wi-Fi 调试

手机和电脑接入同一局域网。在手机开发者选项开启无线调试，选择使用配对码配对。用手机弹窗中的地址和端口执行第一条，按提示输入配对码。第二条使用无线调试主页面显示的连接端口。以下数值仅作示例。

```bash
adb pair 192.168.1.20:37123
adb connect 192.168.1.20:40567
adb devices -l
```

配对后如果已自动连接，可跳过 `adb connect`。新电脑需要重新授权。不要把旧机器的 ADB 私钥、设备地址或配对码写进仓库。更多说明见 [ADB 文档](https://developer.android.com/tools/adb?hl=zh-cn)。

## 5. 覆盖安装和无消耗验收

先确认 `adb devices -l` 中目标设备状态为 `device`。USB 和无线同时在线时，在当前终端运行 `export ANDROID_SERIAL='设备列表第一列的实际值'` 选定一条连接。换设备后执行 `unset ANDROID_SERIAL`。

```bash
adb shell getprop ro.product.model
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n io.github.fate_grand_automata.test/io.github.fate_grand_automata.ui.main.MainActivity
```

Debug 使用仓库自带的 `app/fgadebug.keystore`，换电脑后沿用该文件即可。若流式安装中断，重连后改用 `adb install --no-streaming -r app/build/outputs/apk/debug/app-debug.apk`。签名不匹配或版本降级时先核对包名、签名和 `FGA_VERSION_CODE`，不要直接卸载或清数据。

1. 允许 FGA (Test) 悬浮窗，启用它的无障碍服务。更新后可能需要重新点「开始服务」并同意共享整个屏幕。
2. 打开 B 站国服，进入「强化 → 技能强化」，选中从者，等动画结束。点 FGA 的悬浮播放按钮。
3. 逐个对照三个技能的实际等级和弹窗左侧读数。点「取消」退出即可。**设置更高目标并按「确定」会启动脚本，可能消耗素材和 QP。**
4. 若提示找不到服务器，检查无障碍服务是否仍开启，回到游戏前台，必要时在 FGA 手动选择国服 Cn。小米的无障碍快捷按钮可能误关服务。ADB 能连接也不代表系统允许模拟点击。

## 6. 继续排查国服技能强化

入口见 [AGENTS.md](../AGENTS.md)、[坐标指南](agents/coordinates.md)、[脚本指南](agents/automation-scripts.md) 和 [技能强化说明](../wiki/Skill-Enhancement.md)。本功能处理三个普通技能。脚本通过画面确认进度，无需游戏账号 API。

| 位置 | 作用 |
| --- | --- |
| [AutoSkillSetup](../scripts/src/main/java/io/github/fate_grand_automata/scripts/modules/AutoSkillSetup.kt) | 启动时逐个读取。每次重试换新帧，一次读取内的多次 OCR 共用同一帧 |
| [SkillLocations](../scripts/src/main/java/io/github/fate_grand_automata/scripts/locations/SkillLocations.kt) | 完整等级区域和去掉「等级」前缀的数字区域。脚本坐标按 1440p 表示，图像匹配按 720p 处理 |
| [SkillLevelReader](../scripts/src/main/java/io/github/fate_grand_automata/scripts/modules/SkillLevelReader.kt) | 保留初读结果。仅国服初读为 Unreadable 时，以 0.3 阈值复核完整标签与数字区，要求两处的 N/10 一致 |
| [StandardAutomataApi](../libautomata/src/main/java/io/github/lib_automata/StandardAutomataApi.kt) | 缩放、二值化和 OCR 调用。默认阈值仍为 0.5 |
| [AutoSkillUpgrade](../scripts/src/main/java/io/github/fate_grand_automata/scripts/entrypoints/AutoSkillUpgrade.kt) | 依次升级，确认后等待可信的新等级。持续无进展时停止，防止重复消耗 |
| [SkillLevelReaderTest](../scripts/src/test/java/io/github/fate_grand_automata/scripts/SkillLevelReaderTest.kt) | 模拟 OCR 返回文本，覆盖误读、复核冲突、锁定和其他服务器 |

### 已验证和待验证

- 小米 15 Pro、Android 17、B 站国服、丹驹。第一格 Lv.5 曾读成 `4 S/10`，第二格曾读成 `Sh S10`。两次故障画面回放分别得到 5 / 1 / 1 和 6 / 5 / 1。最终安装版的真实弹窗确认了 6 / 5 / 1。
- 尚需在允许消耗素材时验证最终版连续提升至 6 / 6 / 6，尤其是第三格经过 Lv.5 时的表现。其他机型、模拟器与 USB 直通也需实测。不要把模拟 OCR 的单元测试当作实机连升结果。
- 「技能等级不再提升」表示脚本未确认进度。游戏可能已升级，后面的技能也可能尚未执行。先核对游戏实际等级，再决定是否重试。保留对旧帧和超目标强化的保护。

### 采集诊断信息

以下命令在 FGA 运行后执行。日志和截图保存到仓库外，分享前检查是否含账号或个人信息。

```bash
capture_dir=$(mktemp -d)
fga_pid=$(adb shell pidof -s io.github.fate_grand_automata.test | tr -d '\r')
if [ -n "$fga_pid" ]; then
  adb logcat -d --pid="$fga_pid" > "$capture_dir/fga.log"
fi
adb exec-out screencap -p > "$capture_dir/screen.png"
echo "$capture_dir"
```

普通 logcat 可用来对照 `ScriptManager`、`TapperService`、菜单匹配和点击顺序。要看 OCR 原文，在 Debug 包的 `SkillLevelReader.read` 设置断点，检查技能序号、初读文本、`label` 和 `numericText`。必要时将初读的 `detectText` 结果临时提取为局部变量。避免在调试器里重新调用识别或点击方法。

系统截图曾为 2400×1080，而 FGA 的 MediaProjection 帧为 1600×720。同一画面经不同缩放路径可能读出不同字符。复现时优先检查脚本实际收到的帧，并记录技能位置、游戏等级、目标等级和截图模式。旧机器的临时调试程序和截图未纳入 Git。
