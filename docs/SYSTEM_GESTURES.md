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
reboot. On rooted Android 8–10, the separate root helper starts automatically as
described below. Screen-edge navigation is not fully blocked in basic mode.

## Implementation

### Vendor screenshot gestures / 厂商三指截屏

Raddy P1 的 Android 16 固件另有系统全局开关
`global/three_finger_screenshot`，不受通知栏／导航栏 Binder token 控制。
版本 5 的无线调试辅助服务仅在已识别的 Raddy P1 上临时关闭这个已存在且值为 1
的开关。触摸板隐藏菜单并保持前台焦点时生效；显示菜单、失去焦点、退出或停止
续租后恢复原值。原本关闭、缺失或未知值均不改动。其他机型尚未适配此开关。

升级 APK 后，在「系统手势保护」中重新激活旧版辅助服务。已有的本机无线调试
配对仍可复用；无需删除 Mac 蓝牙配对。版本 5 起辅助服务会在原 APK 被替换后退出。

系统手势保护不是跨机型的全部手势开关：厂商侧边栏、游戏工具和快捷操作需要
独立验证。电源键仍由系统处理，音量键保留用于显示触摸板菜单。

The screenshot override uses a separate worker and the existing 1.2-second UI lease.
An expired lease or supervisor pipe EOF restores the setting. The supervisor recovers
the durable original value if the worker exits unexpectedly; a process-wide file lock
prevents different helper instances from restoring over an active session. The journal
is kept under a private shell-owned directory in `/data/local/tmp`. If both processes
are killed together or power is lost, recovery occurs on the next helper activation;
there is no boot service, and immediate recovery across power loss is not guaranteed.
Restoration only changes the value if it still equals the override (0). An external
write of the same value cannot be distinguished from the temporary override.

This adapter is opt-in through existing system-gesture protection and uses its
authorized shell identity; it does not grant the APK system-settings permissions.
Navigation protection may remain available on older helpers without vendor protection.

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

## Automatic root activation on Android 8–10

On rooted Android 8–10, opening DroidPad automatically starts its bundled helper
when gesture protection is enabled. Authorize DroidPad in the normal root-manager
dialog and remember the choice. Opening the app after a reboot activates the
helper again; entering the touchpad with the menu hidden applies protection.
There is no boot script and no computer is needed. Android 11+ continues to use
the non-root wireless-debugging route.

If root is unavailable, denied or times out, ordinary touch controls remain
available. Automatic authorization stops until you use **Try root activation
again** in **System gesture protection**, or re-enable protection there. A failed
attempt is remembered across app restarts to avoid repeated authorization dialogs.
Disabling gesture protection also disables automatic activation.

荣耀 8 的 Android 9 / LineageOS 16 可以随 APK 自动启动 root 辅助服务。首次在
Magisk 等 root 管理器中允许 DroidPad 并记住授权；之后手机重启，只需打开应用并
进入触控板，即可恢复通知栏和系统导航保护，无需电脑。拒绝或激活失败后不会反复
请求授权，可在「系统手势保护」中重试。显示菜单、失去焦点或退出触控板时解除保护。

The app invokes `su` as its own UID; root-manager policy remains under user control.
Activation runs separately from Activity focus so its authorization dialog does
not cancel startup. The helper holds a lock in private app storage and reports a
heartbeat to an app-owned file. Startup verifies that the heartbeat advances,
not just that a status file exists. If the helper dies during touchpad use, activation
is checked again at most once every five seconds; failed authorization still needs
a manual retry. Helpers started from the APK exit when an update removes that APK,
so reopening uses the updated code. Only the touchpad UI writes protection leases;
they expire after 1.2 seconds without a responsive foreground UI. The helper
releases its StatusBar Binder token on exit; no permanent system setting changes.

For development or manual activation, the computer tool remains available:

```sh
python3 tools/android/gesture_guard.py --serial YOUR_DEVICE_SERIAL
python3 tools/android/gesture_guard.py --serial YOUR_DEVICE_SERIAL --stop
```

It requires `su 0` and a computer with Python 3 and ADB. `--stop` releases the
current helper; disable protection in the app to also prevent automatic activation.
When migrating from an older computer-started helper, stop it once before opening
the updated app. Old helper binaries cannot detect APK replacement.

开发调试时，可单独编译 `GestureGuardServer.java` 及其 `RootBacklight`、`BacklightNodes`、`BacklightSession`、`TouchPowerGuard`、`GuardLease` 依赖为 DEX，并指定
`--helper-dex /path/to/classes.dex` 来替换辅助服务，无需覆盖安装 APK 或中断蓝牙连接。
不指定此参数时仍使用已安装 APK 内的辅助服务。`--stop` 可停止任一方式启动的服务。

## Prefer backlight off / 优先关闭背光

**Area settings → Gestures and power → Prefer turning off the backlight** is enabled
by default on all models, together with minimum brightness. While the foreground
touchpad menu is hidden, the activated system-gesture helper first probes standard
`/sys/class/backlight` interfaces and LCD backlight nodes in `/sys/class/leds`.
It requires an accessible, writable node with a valid range and one active panel;
notification and flash LEDs are excluded. It must also identify one touch controller
with supported, readable runtime power state and writable keep-awake control.
Unsupported, ambiguous or denied interfaces fall back to ordinary minimum window brightness. Both the root route
and the current wireless-debugging helper can probe with their own permissions;
shell permissions often do not allow hardware backlight writes. Existing version-2/3
wireless helpers remain compatible for gesture protection and use minimum brightness
until reactivated with the updated APK's version-4 helper. Older manual root helpers
also retain gesture protection without receiving dark requests from the new app.

所有机型默认「优先关闭背光」：有可用权限和接口时尝试关背光，否则自动使用最低
亮度。需要开启最低亮度，并激活系统手势保护辅助服务。按音量键显示菜单时点亮，
收起菜单后关闭；设置、失去焦点或离开触控板时恢复。可在「区域设置 → 手势与省电」
关闭此选项，仅保留最低亮度。辅助服务必须能够保持并检查触控运行时电源状态，
否则保留最低亮度。厂家私有的触控省电模式还需独立适配，实际节电幅度尚未测量。
完整策略、当前适配范围和限制见[触控与背光](TOUCH_POWER.md)。

The helper starts a separate privileged backlight worker with a private stdin pipe.
UI timestamps expire after 1.2 seconds; a stalled app or supervisor cannot keep the
light off. EOF restores light and touch power policy if the supervisor dies, and the supervisor restores
both if the worker dies or cannot service a menu/exit request. Cleanup preserves
Android's own brightness changes and does not relight a device Android has put to
sleep. No persistent brightness setting is modified. Drivers must accept zero;
failure leaves the normal minimum brightness in effect. The worker waits for the
window brightness ramp to settle before going dark so its recovery value is the
minimum, not an intermediate ramp level. Physical touch with a dark
panel still needs verification on each device/firmware.

Minimum window brightness uses `1/255` because Honor 8's Android 9 ROM ignored an
exactly-zero override and retained brightness 255. This feature keeps Android
awake for touch; it does not suspend the system or switch display power off.

## Open-source notices

See [dependencies, licenses and rebuilding](../third_party/README.md). License texts
are bundled in the APK; corresponding LibADB/SPAKE2 sources are supplied in the
repository and release downloads. DroidPad permits modifying and relinking these
components, including reverse engineering to debug those modifications.

## Validation

Raddy P1 / Android 16, screenshot adapter: release build and lint passed, with
89 JVM tests (zero failures). The installed signed APK's hash matched the artifact.
Real device setting reads confirmed 0 while the touchpad menu was hidden, 1 when
the volume-key menu was shown and on Home, and 0 after returning to the touchpad.
The app reported vendor suppression active; Mac HID connection remained available.
The actual adapter run in a separate test supervisor restored the original value
after supervisor suspension (1.506 s), supervisor SIGKILL (0.322 s), and worker
SIGKILL (0.201 s). These are single observations, not latency guarantees. Wireless
debugging was disabled again after helper activation. No phone reboot was performed.
The user confirmed that physical three-finger downward swipes no longer took a
phone screenshot and performed the Mac gesture normally. App diagnostics recorded
five downward gestures accepted by Android HID (5/5); this send count alone is not
an independent measurement of Mac actions.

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

Automatic root activation on Honor 8 / Android 9: the app requested authorization
through Magisk and started the helper from its installed APK. Reopening reused a
single running helper; stopping both app and helper, then opening the app, restored
protection without a computer activation command or another authorization dialog.
A killed helper recovered in about 1.03 seconds in one observation. APK replacement
terminated the old helper and opening the updated app started its bundled copy.
Top-edge gestures were blocked with the menu hidden and available with it shown.
A 1.6-second app suspension and force-stop both released navigation restrictions.
No phone reboot was performed: missing-process recovery was simulated instead.
The release build and lint passed; all 63 JVM tests passed. Automatic root startup
on Android 8 and 10 has not been device-tested.
Final helper descriptors stayed at 34 during 46.39 seconds of active
protection, and a second helper invocation exited without creating another service.

Earlier backlight-only control on Honor 8 / Android 9: an exactly-zero window override left
Android at brightness 255 and hardware backlight 9960. The positive minimum uses
Android brightness 1 / hardware 39; the helper sets hardware brightness to zero
while Android remains awake. Volume-key menu display restored hardware 9960 and
hiding it returned to zero. Injected touch events still reached the app while dark. The user also confirmed
that physical finger movement controlled the Mac cursor and a volume key lit the menu.
App/supervisor suspension, worker/supervisor termination and force-stop all restored
light. The settled-ramp revision restored hardware 39 when the worker was killed.
Other physical devices have not yet been tested with backlight off, and battery
savings have not been measured.

The authenticated version-3 bridge was exercised under root on Honor 8: backlight
requests, restoration, and legacy opcode-1 compatibility passed. Its shell UID 2000
route was rejected by this Android 9 ROM for missing STATUS_BAR permission before
activation; no system permission was changed. New wireless-helper behavior on an
Android 11+ device has not been device-tested in this change.

The final release passed all 67 JVM tests, 99 isolated gesture/area/idle checks,
and lint (no errors). During a 25-second final observation, helper/worker file
descriptors stayed at 35/33 with backlight zero. System processes and boot ID
remained unchanged throughout testing. These are historical results for the earlier
backlight-only implementation. Subsequent three-finger tests found contact loss, also
reproduced outside DroidPad on the user's replacement screen. The current policy
retains minimum brightness when touch runtime state is unobservable, as on this
Honor 8. Current adapter tests and physical-test limits are documented in
[TOUCH_POWER.md](TOUCH_POWER.md).
