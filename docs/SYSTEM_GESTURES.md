# System gesture protection / 系统手势保护

从 1.2.0 开始，可在 DroidPad 内完成非 root 设置，无需安装 Shizuku。
在触控板中按音量键显示菜单，选择「系统手势保护」；应用设置中也有入口。

1. Android 11 及以上，连接 Wi-Fi，并在系统设置中开启开发者选项。
2. 点击「开始设置 / 重新激活」，允许 DroidPad 通知，开启系统「无线调试」。
3. 选择「使用配对码配对设备」，保持此窗口打开。
4. 下拉通知栏，展开 DroidPad 通知，点击「输入配对码」，输入六位数字并发送。
5. 返回 DroidPad，确认显示「保护服务已就绪」。

若通知被禁用或自动发现失败，可使用分屏和「手动设置」填写配对端口、
配对码，再填写无线调试主页上的连接端口。两种端口不同。
系统若不允许无线调试或限制 shell 权限，应用仍可使用普通触控板模式，
但屏幕边缘可能触发系统手势。无需为此开启 root。

激活后可以关闭无线调试；手机重启后需重新激活，已有配对记录通常可复用。
仅在触控板前台、菜单隐藏时限制通知栏、快捷设置、Home、Recents 和 Back；
音量键显示菜单、进入设置、切换应用时解除限制。也可在设置页关闭保护。

## Built-in setup

Android 11+ devices with wireless debugging can pair and activate directly in the
APK. No root, computer or Shizuku installation is required. Open **System gesture
protection** in the touchpad menu or Settings and follow the three setup steps.
Enter the system pairing code through DroidPad's notification while the pairing
dialog remains open. Manual pairing and connection ports are available for split
screen use. Wireless debugging requires Wi-Fi during activation. Firmware may
restrict shell permissions, so full protection is not guaranteed on every brand.

After activation, wireless debugging may be turned off. Reactivate after a phone
reboot. Android 10 retains ordinary touch controls; on-device wireless pairing
requires Android 11+. Screen-edge navigation is not fully blocked in basic mode.

## Implementation

All ADB pairing/connection sockets target `127.0.0.1`. Discovery rejects services
whose addresses do not belong to this device. The pairing key is kept in private
non-backed-up app storage; pairing codes are transient. The APK starts its own
helper under UID 2000 (ADB shell), then disconnects from ADB.

The helper has no command execution API. Its local protocol only checks status,
renews protection and releases protection. It binds only to loopback and uses
mutual HMAC authentication with a random 256-bit key and fresh nonces. The key is
stored in private non-backed-up app storage and passed to the shell process over
ADB stdin, never in process arguments. Each connection owns a separate StatusBar
Binder token. A heartbeat from the UI thread expires after 1.2 seconds, releasing
navigation if the app hangs. Disconnection releases the token, and Android clears
tokens if the helper process dies. No persistent navigation setting is changed.

The setup foreground service is visible and expires after five minutes; it stops
after activation or cancellation. The setup permission itself must be authorized
by the user through Android. Installing an APK cannot silently grant it.

## Legacy root helper

The 1.1.3 root/debug helper remains supported for existing users:

```sh
python3 tools/android/gesture_guard.py --serial YOUR_DEVICE_SERIAL
python3 tools/android/gesture_guard.py --serial YOUR_DEVICE_SERIAL --stop
```

It requires `su 0` and a computer with Python 3 and ADB. It is optional and separate
from the built-in non-root route. Run it again after reboot if using that route.

荣耀 8 的 Android 9 / LineageOS 16 可以使用此 root 辅助服务，不需要 Android 11
的无线调试配对。仅安装 APK 不会启动此服务；激活后按音量键可切换菜单与保护状态。
本方案没有开机自启，也不会在打开 APK 时自动执行 root 命令。手机重启后必须
重新运行上述激活命令；服务仍在运行时，重新进入触控板会自动恢复保护。

开发调试时，可单独编译 `GestureGuardServer.java` 为 DEX，并指定
`--helper-dex /path/to/classes.dex` 来替换辅助服务，无需覆盖安装 APK 或中断蓝牙连接。
不指定此参数时仍使用已安装 APK 内的辅助服务。`--stop` 可停止任一方式启动的服务。

## Open-source notices

See [dependencies, licenses and rebuilding](../third_party/README.md). License texts
are bundled in the APK; corresponding LibADB/SPAKE2 sources are supplied in the
repository and release downloads. DroidPad permits modifying and relinking these
components, including reverse engineering to debug those modifications.

## Validation

Raddy P1 / Android 16 (userdebug): notification-based pairing, manual activation,
automatic reactivation, and helper UID 2000 were verified. All four screen edges
remain in the touchpad while the menu is hidden. Showing the menu restores the
notification shade and Home. Turning wireless debugging off and reopening the
app keeps protection available. A stopped app UI released restrictions in 1.28 s;
killing the helper released them in 0.08 s. Force-stopping the app also released
restrictions. 39 JVM unit tests passed, including expiry and authentication tests.
Other firmware has not been device-tested with this non-root activation route.

Honor 8 / Android 9 (LineageOS 16, rooted): the optional root helper blocked two
consecutive notification-shade swipes while the touchpad was active. The volume
key restored normal shade access, and hiding the menu re-enabled protection.
Stopping the helper cleared both StatusBar restriction flags. Fixed a descriptor
leak in the helper: Android streams do not own a supplied FileDescriptor, so all
Os.open calls now have explicit Os.close cleanup. The old helper reached 1024
open descriptors; the fixed helper stayed at 33 during a 61-second observation
with fresh status updates and active protection throughout.
