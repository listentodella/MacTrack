Android 8.0+ · BLE HID on Android 8 (experimental), classic HID Device on Android 9+.

下载安装 `DroidPad-1.3.0.apk`，可覆盖更新并保留配对和设置。

本版补齐四指上下左右操作、四指捏合／张开、三指查词、可选三指拖移，新增
横向滚动、惯性滚动、双指双击缩放切换、可配置的旋转和右边缘内滑。
按音量键打开菜单，选择「手势设置」即可调整动作、快捷键和触发距离。
三指下滑默认改为查看当前应用全部窗口，可自行映射回显示桌面。

横向滚动与前进／后退可二选一；双指双击开启时，右键会等待 280 毫秒。
应用列表和通知中心需在 Mac 设置对应快捷键，旋转需指定目标应用的快捷键。
这些功能仍通过鼠标／键盘实现，缩放为分档操作，不包含苹果原生连续手势、
智能缩放或 Force Touch。详见[手势说明](https://github.com/listentodella/MacTrack/blob/main/docs/GESTURES.md)。

保留内置免 root 系统手势保护、自定义触控区、横屏全屏、最低亮度、音量键
菜单和起步延迟优化。支持无线调试的 Android 11+ 可在 APK 内激活系统手势
保护，无需 Shizuku；手机重启后仍需重新激活。

修复可选 root 系统手势辅助服务的文件句柄泄漏，避免运行一段时间后保护失效。
荣耀 8 / Android 9 已验证顶部下拉屏蔽和音量键恢复操作。已 root 的 Android 8–10
现在会随 APK 自动激活辅助服务；首次允许并保存 root 授权后，手机重启只需打开应用
并进入触控板。拒绝或失败后可在设置中重试，不会反复请求授权；
详见[系统手势说明](SYSTEM_GESTURES.md)。

Version 1.3 adds complete four-finger mappings, optional three-finger drag, lookup,
horizontal/inertial scrolling, double-tap page zoom, and configurable rotation and
right-edge actions. Open Gesture settings from the volume-key menu. Three-finger
down now opens App Exposé by default and can be rebound to Show Desktop.

Horizontal scrolling and browser navigation are selectable alternatives.
Double tap delays right-click by 280 ms. App launcher/Notification Center need
Mac shortcut setup; rotation needs app-specific bindings. This release uses
standard mouse/keyboard events, not native Apple multitouch or Force Touch.

The optional root gesture helper now closes its file descriptors explicitly,
preventing protection from expiring after descriptor exhaustion. Android 9 on
Honor 8 was tested. On rooted Android 8–10, opening DroidPad now activates the
helper automatically, including after reboot. Authorize and remember DroidPad in
your root manager once. Failed authorization requires a manual retry in System
gesture protection; no boot service is installed.

Install the APK; checksum and dependency source archives are optional downloads.

增加背光省电：所有机型优先通过已激活的辅助服务尝试关闭背光，不支持或权限不足
时回退最低亮度。进入触控板且菜单隐藏时生效；
按任一音量键点亮菜单，退出触控板恢复亮度。开关位于「区域设置 → 手势与省电」。
同时修正部分 Android 9 ROM 忽略零亮度请求的问题。背光辅助进程带心跳恢复，
应用或辅助进程异常退出时恢复背光；实际节电幅度尚未测量。

All models now prefer turning off an accessible backlight through the privileged
helper, falling back to minimum brightness when unavailable. Volume keys restore
the lit menu. Window dimming now uses the smallest
positive brightness step, avoiding ROMs that ignore an exactly-zero override.

三指滑动增加短暂掉点恢复：同一触点组在 80 毫秒内补回一指后重新计算滑动距离，
避免某些触摸控制器短暂丢点使整次操作作废。已触发手势不会重复执行，三指拖移
仍在抬指时立即释放。

Three-finger swipes can resume after a brief single-contact interruption, using a
fresh origin and the usual distance threshold. Completed swipes never fire twice.

背光省电现在优先保证触控电源状态：通过可识别的标准运行时电源管理接口保持 TP
唤醒，再尝试关背光并持续检查。TP 仍进入休眠、接口不可用或状态无法确认时，
回退最低亮度；退出和故障时恢复原有策略。当前支持范围是 Linux runtime PM，
厂家私有的休眠/扫描模式仍需针对具体驱动适配，不能保证所有芯片保持全速。
详见 [触控与背光](TOUCH_POWER.md)。

Backlight-off sessions now hold and monitor touch runtime power where the standard
Linux interface is available. Missing controls, unobservable states, or touch sleep
fall back to minimum brightness. Exit and failure restore the previous power policy.
Vendor-specific internal scan/doze modes still require a verified driver adapter.
