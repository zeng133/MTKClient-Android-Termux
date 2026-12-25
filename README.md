# MTKClient-Android-Termux

Android 原生 Compose 图形界面，调用 Termux 中已经配置好的 MTKClient。当前版本只开放 GPT 读取和分区备份，不提供写入、擦除、解锁或刷写入口。

## 主分支

当前正式集成分支：`main`

## 设计

- Android App：Jetpack Compose + 官方 Miuix UI，显示后端状态、GPT 分区、备份操作和实时日志。
- Termux 后端：本机 HTTP 服务，仅监听 `127.0.0.1:18765`，使用随机 Bearer token。
- MTKClient：调用用户现有的 `~/mtkclient` 和 `~/mtk-venv/bin/python`，不复制或修改 MTKClient 核心代码。
- 每次 GPT 或分区读取都启动独立 MTKClient 子进程，避免 PyUSB/libusb context 被旧进程缓存。
- 分区备份写入 `~/mtk-backup/`，完成后计算文件大小和 SHA-256。

## Termux 环境要求

当前脚本按以下路径适配：

- MTKClient：`$HOME/mtkclient`
- Python：`$HOME/mtk-venv/bin/python`
- Root：`/system/bin/su`
- 备份目录：`$HOME/mtk-backup`

不要移动或覆盖已经调通的 `usblib.py`。本项目只调用现有 MTKClient。

## 安装后端

在 Termux 中执行：

```bash
git clone https://github.com/zeng133/MTKClient-Android-Termux
mkdir -p ~/mtkclient-gui
cp ~/MTKClient-Android-Termux/termux_backend/backend.py ~/mtkclient-gui/
cp ~/MTKClient-Android-Termux/termux_backend/start_backend.sh ~/mtkclient-gui/
cp ~/MTKClient-Android-Termux/termux_backend/stop_backend.sh ~/mtkclient-gui/
chmod +x ~/mtkclient-gui/start_backend.sh ~/mtkclient-gui/stop_backend.sh
bash ~/mtkclient-gui/start_backend.sh
```

首次启动会创建随机访问令牌：

```
~/.config/mtkclient-gui/token
```

将令牌复制到 Android App 的“访问令牌”栏。

停止后端：

```bash
bash ~/mtkclient-gui/stop_backend.sh
```

## Android App 构建

### 自动构建 APK（推荐）

每次向 `main` 或开发分支 `gui-prototype` 推送提交后，GitHub Actions 会自动构建 Debug APK：

https://github.com/zeng133/MTKClient-Android-Termux/actions/workflows/android.yml

构建成功后，在对应 workflow run 的 **Artifacts** 区域下载 `MTKClient-Mobile-debug`。APK 文件名为 `app-debug.apk`。

### 本地构建

使用 Android Studio 打开仓库根目录，并使用 JDK 17、Gradle 9.6.0、Android SDK Platform 37.0 和 Build Tools 36.0.0。当前仓库尚未提交 Gradle Wrapper，因此本地需要安装并选择 Gradle 9.6.0。然后执行：

```bash
gradle --no-daemon :app:assembleDebug
```

APK 输出位置：

`app/build/outputs/apk/debug/app-debug.apk`


### Miuix 界面

Android UI 已接入官方 [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix)（`top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc06`）。当前主界面使用 Miuix Theme、SmallTopAppBar、TabRow、Card、TextField、Checkbox、Switch 和进度条组件；浅色/深色主题由 App 内的主题开关控制。Miuix 上游目前将该库标记为实验性项目，后续版本升级需重新跑 Android 构建与界面回归。

## Android 原版 GUI 布局

当前 Android App 正在按上游 `mtk_gui.py` 的主窗口组织方式还原功能，采用原生 Compose 控件，而不是在 Android 中运行 Qt：

- **读取（Read partition(s)）**：GPT 分区列表、全选、Dump GPT、读取多个选定分区；另有 User flash、Preloader/Boot1、Boot2 和 RPMB 快捷读取。
- **写入（Write partition(s)）**：按 GPT 分区选择镜像文件，支持从 Android 系统文件选择器导入镜像到 Termux；Flash Tools 中提供 User、Boot1、Boot2、RPMB 整区写入入口。
- **擦除（Erase partition(s)）**：选择多个 GPT 分区批量擦除，并提供 Preloader/Boot1、Boot2、RPMB 专用入口。
- **Flash Tools**：整区读取/写入、Bootloader Lock/Unlock，以及按字节偏移读取/写入、按扇区偏移擦除。
- **Keys**：调用原版 DA 密钥生成流程，提取 RPMB/FDE 等密钥信息；新生成的 `hwparam.json` 会复制到备份目录，支持从 App 导出。
- **Debug Log**：实时显示 MTKClient 输出，显示当前命令和整批进度，解析真实 CLI 字节进度，并列出备份文件；可用 Android「创建文件」界面导出。
- **连接设置**：DA Loader、Preloader、IoT、Serial Port 参数及深浅色主题；芯片型号、HW Code、BROM/Preloader/DA 模式从 MTKClient 实际日志中提取。
- **高级命令**：保留完整 mtk.py / stage2.py 命令控制台，供未制作表单的高级功能使用。

> 与原版 Qt GUI 的差异：Android 版采用 Compose 界面和独立 MTKClient 子进程执行任务，不复用原版 Qt 中常驻的 DaHandler/DA 会话。每项操作会重新运行 CLI 并重新连接设备；这保留了命令能力，但连接节奏可能与桌面原版不同。Serial Port 当前由用户手动填写设备路径，尚未复刻 Qt 的 PySerial 端口枚举对话框。芯片/连接状态仅在 MTKClient 日志报告后显示，实际支持的操作仍由芯片、BROM/Preloader/DA 阶段和 Loader 决定。

### Android 文件交互

1. 在写入页面为目标分区点击「从手机选择镜像」。
2. 选择文件后，App 会上传到 Termux 后端的 `~/.config/mtkclient-gui/inbox/`，并自动填入该分区路径。
3. 在 Flash Tools 页面可分别导入 User、Preloader、Boot2、RPMB 镜像。
4. 读取结果暂存于 `~/mtk-backup/`；在 Debug Log 页面点击文件旁的「导出」，再选择手机的保存位置。

读取、写入和擦除批次会作为单个任务运行，停止按钮会终止当前命令。批量读取中停止时，只删除当前未完成的输出文件，已经完成的文件会保留。进度条显示批次步骤进度和从 MTKClient 原始输出解析的当前读写百分比。

## 原版 MTKClient 命令控制台

Android App 的「原版命令」页面提供通用命令输入框，执行当前 Termux 中 `~/mtkclient/mtk.py` 支持的命令。输入时不需要写 `python mtk.py` 前缀。例如：

```bash
printgpt
r boot ~/mtk-backup/boot.bin
rf ~/mtk-backup/flash.bin
rs 0x1000 0x200 ~/mtk-backup/sectors.bin
ro 0x128000 0x200000 ~/mtk-backup/range.bin
w boot ~/mtk-backup/boot.bin
e cache
da seccfg unlock
reset
```

控制台覆盖原版 CLI 命令组：

- 分区 / 闪存：`printgpt`、`gpt`、`r`、`rl`、`rf`、`rs`、`ro`、`w`、`wf`、`wl`、`wo`、`e`、`es`、`ess`、`footer`。
- 设备 / 模式：`reset`、`meta`、`meta2`、`gettargetconfig`、`logs`、`devices`。
- BootROM / Preloader：`dumpbrom`、`dumpsram`、`dumppreloader`、`payload`、`crash`、`brute`、`peek`、`stage`、`plstage`。
- DA 子命令：`da peek`、`da efuse`、`da generatekeys`、`da keyserver`、`da meta`、`da vbmeta`、`da nvitem`、`da patchmodem`、`da imei`、`da rpmb`、`da memdump`、`da memdram`、`da dumpbrom`、`da poke`、`da seccfg`。
- 其他：`fs`、`script`、`multi`。

命令的具体参数以设备当前安装版本的 `python mtk.py -h` 和 `python mtk.py <命令> -h` 为准。某些命令取决于 SoC、BROM / Preloader / DA 模式、DA 类型或目标设备实现；命令出现在列表中不代表每台设备都支持。

### Stage2 工具

原版仓库另有独立的 `stage2.py`，命令页使用 `stage2` 前缀调用，例如：

```bash
stage2 rpmb
stage2 preloader --filename ~/mtk-backup/preloader.bin
stage2 data --start 0 --length 0x100000 --filename ~/mtk-backup/userdata-head.bin
stage2 boot2 --filename ~/mtk-backup/boot2.bin
stage2 memread 0x200000 0x100 --filename ~/mtk-backup/memory.bin
stage2 memwrite 0x200000 11223344
stage2 keys --mode dxcc
stage2 seccfg unlock
stage2 reboot
```

Stage2 需要设备已处于其支持的 BROM/Stage2 通信状态，不等同于普通 Preloader → DA 连接。Stage2 命令是否适用于当前芯片取决于硬件实现和连接阶段。

### 高风险命令确认

写入、擦除、设备模式切换、Payload、脚本/多命令，以及 DA 内存写入、SECCFG、RPMB 写入/擦除等操作，需要在 App 输入完整确认语句：

`我确认本操作可能修改设备`

后端会再次校验确认语句。App 不会把输入内容作为 shell 脚本执行，而是解析参数后调用白名单中的 MTKClient 命令。执行中的命令仍可使用「停止」按钮终止。

> 写入、擦除和解锁操作可能导致数据丢失或设备无法启动。操作前请先备份对应分区，并确认目标分区、镜像和设备型号。

### 更新已安装的 Termux 后端

在功能分支测试期间，先更新仓库并复制新版后端。执行前先停止旧后端：

```bash
bash ~/mtkclient-gui/stop_backend.sh
cd ~/MTKClient-Android-Termux
git fetch
git checkout feature/full-mtkclient-console
git pull
cp termux_backend/backend.py ~/mtkclient-gui/backend.py
bash ~/mtkclient-gui/start_backend.sh
```

## Termux 外部命令权限

App 的“启动后端”按钮使用 Termux 的 `RUN_COMMAND` Intent：

1. 在 `~/.termux/termux.properties` 中设置 `allow-external-apps=true`。
2. 在 Termux 的 Android 应用权限设置中允许外部应用执行命令（如果系统/Termux 版本提供该授权项）。
3. 重启 Termux。

也可以先在 Termux 手动启动后端，再在 App 中测试连接。

Termux 文档：https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent

## 使用顺序

1. 在 Termux 启动后端并复制 token。
2. 在 App 输入 token，点击“测试连接”。
3. 点击“连接设备 / 读取 GPT”。
4. 按已经验证成功的方式让词典笔进入 Preloader。
5. 在分区页选择分区并执行只读备份。
6. 备份文件位于 `~/mtk-backup/`，可用 `sha256sum` 再次校验。

## 安全范围

本版本后端仅提供：

- `POST /api/connect`：运行 `printgpt`
- `POST /api/backup`：运行 `r <partition> <output>`
- `POST /api/stop`：停止当前 MTKClient 任务（GPT 读取或分区备份）
- `GET /api/state`：查询状态、分区和日志

## 停止当前任务

App 在 GPT 读取或分区备份运行期间会启用红色「停止」按钮。点击后，后端通过 Root 向本次 MTKClient 独立进程组发送终止信号；若进程未及时退出，会在短暂等待后强制终止。

- 停止只针对当前 MTKClient 任务，不会退出 Termux 或停止后端服务。
- 被停止的备份会删除本次未完成的输出文件，避免将不完整镜像误认为有效备份。
- 日志和任务状态会标记为「用户已停止」。
- 请勿在设备正在执行其他关键操作时反复点击；停止信号发出后等待状态更新。

不包含写入、擦除、解锁、格式化或刷写 API。后端绑定回环地址并要求随机令牌。仍应仅在可信设备上安装和使用。
