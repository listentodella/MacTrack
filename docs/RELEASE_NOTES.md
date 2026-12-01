Android 10+ · Bluetooth HID Device required · Mac needs no companion app.

下载安装 `DroidPad-1.1.3.apk`，无需下载源码或校验文件。首次安装时按 Android
提示允许浏览器或文件管理器安装应用，随后授予 DroidPad 蓝牙权限。

- 简体中文和英文界面，包含设置、配对和帮助。
- 默认横屏全屏进入触控板，无需打开系统自动旋转。
- 菜单默认隐藏，按任一音量键显示或收起；显示菜单时恢复系统亮度。
- 隐藏菜单时拦截返回；root／调试设备可启用可选辅助进程，完整屏蔽系统边缘手势。
- 手机默认使用全屏触控区，平板默认使用右下角区域，位置和大小都能调整。
- 双指浏览器前进／后退、捏合缩放，以及可选的“减少起步延迟”。

This release provides English and Simplified Chinese, landscape entry, hidden
controls toggled with either volume key, configurable touch regions, browser
shortcuts and optional idle latency protection. The APK is signed with this
fork's stable key so subsequent releases can update the installation.

Install the `.apk` asset; the `.sha256` file is optional verification data.
Android 10 or later and Bluetooth HID Device support are required. Browser
gestures send Mac keyboard shortcuts. Device firmware may still suppress large
palm contacts. Ordinary apps cannot fully block Android Home or notification
gestures. Rooted/debug devices can opt into the included `DroidPad-gesture-guard.py`
helper, which releases system gestures when the menu is shown or the app exits.
See [system gesture setup](https://github.com/listentodella/MacTrack/blob/main/docs/SYSTEM_GESTURES.md).
