# MTKClient-Android-Termux

Android 原生 Compose 图形界面，调用 Termux 中已经配置好的 MTKClient。当前原型只开放 GPT 读取和分区备份，不提供写入、擦除、解锁或刷写入口。

## 当前分支

开发分支：`gui-prototype`

## 设计

- Android App：Jetpack Compose，显示后端状态、GPT 分区、备份操作和实时日志。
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
git clone -b gui-prototype https://github.com/zeng133/MTKClient-Android-Termux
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

每次向 `gui-prototype` 分支推送提交后，GitHub Actions 会自动构建 Debug APK：

https://github.com/zeng133/MTKClient-Android-Termux/actions/workflows/android.yml

构建成功后，在对应 workflow run 的 **Artifacts** 区域下载 `MTKClient-Mobile-debug`。APK 文件名为 `app-debug.apk`。

构建环境固定为：

- JDK 17
- Gradle 9.6.0
- Android Gradle Plugin 9.4.0
- Android SDK Platform 37 / Build Tools 36.0.0

也可以在 Actions 页面手动运行 **Android debug APK** workflow。

### 本地构建

使用 Android Studio 打开仓库根目录，并使用 JDK 17、Gradle 9.6.0 和 Android SDK Platform 37。当前仓库尚未提交 Gradle Wrapper，因此本地需要安装并选择 Gradle 9.6.0。然后执行：

```bash
gradle --no-daemon :app:assembleDebug
```

APK 输出位置：

`app/build/outputs/apk/debug/app-debug.apk`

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
- `GET /api/state`：查询状态、分区和日志

不包含写入、擦除、解锁、格式化或刷写 API。后端绑定回环地址并要求随机令牌。仍应仅在可信设备上安装和使用。
