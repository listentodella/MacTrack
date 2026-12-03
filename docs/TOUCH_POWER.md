# Touch power and backlight / 触控与背光

The policy is: prefer backlight off; keep touch in normal operation independently
when the driver supports it; otherwise retain minimum brightness. An accessible
backlight node alone is insufficient evidence that touch will keep working.

策略是优先关闭背光，尽可能让触控独立保持正常；无法兼容时使用最低亮度。
不会以“当前没有触摸事件”判断 TP 休眠，也不会在丢失第三指时合成触点。

## Current adapter

`TouchPowerGuard` implements the documented Linux runtime-PM interface:

| Interface | Use |
| --- | --- |
| `/sys/class/input/input*/properties` | `INPUT_PROP_DIRECT` identifies screen input, excluding ordinary mice/touchpads |
| Input device's `device` link | Select the actual controller under `/sys/devices`; do not climb to a shared I2C/SPI bus |
| Controller `power/control` | Snapshot `auto`/`on`; temporarily hold `on` during dark sessions |
| Controller `power/runtime_status` | Require `active` before darkening; check continuously while dark |

Exactly one physical controller must be identifiable. Multiple direct controllers,
missing permissions, unreadable attributes and `unsupported`/unknown power states
use minimum brightness. Identical aliases are deduplicated. Foldables and unusual
input layouts require explicit association with the active panel before darkening.

The worker requests `on`, allows at most 500 ms for the runtime state to become
active, waits for the window brightness ramp to settle for 300 ms, then writes zero.
It checks touch power immediately afterward and on each loop (nominally 100 ms,
subject to OS scheduling). A lost hold, suspended/resuming state while dark, or
failed read restores brightness and releases the hold. An ignored zero write is
bounded to 20 attempts. Failures latch minimum brightness for the lifetime of the
helper, avoiding repeated dark/light cycles every time the menu closes. Replacing
or restarting the helper permits a fresh attempt.

The normal window minimum remains `1/255`. No persistent system brightness or
touch power setting is written. The app's existing user option to disable backlight
off still overrides probing.

Protocol version 4 advertises this policy. The current app sends no backlight-off
requests to legacy v2/v3 wireless helpers or old root helpers without the new status
marker, while retaining their navigation protection. Reactivate the wireless helper
after upgrading to use the new policy; APK-started root helpers exit on replacement.

## Recovery

Both worker and supervisor retain the original runtime policy. UI leases expire
after 1.2 seconds; menu/exit, stale lease or pipe EOF restores light before releasing
touch power. If a child stalls on close, its supervisor terminates it and uses its
independent snapshots for cleanup. A killed worker is recovered by the supervisor;
a killed supervisor is recovered by the worker when stdin closes. Simultaneous
loss of both processes cannot be recovered by an in-process watchdog.

Cleanup changes `on` back to `auto` only when this session originally observed
`auto`; an original `on` is preserved. Android's newer nonzero brightness value is
not overwritten. If Android is no longer interactive, the worker releases touch
power without turning the screen back on. No system-wide suspend request is made.

## Limits and further drivers

Linux `power/control=on` prevents **runtime** suspend. It does not override every
display notifier, system suspend, proprietary firmware doze mode or touch filtering
algorithm. `runtime_status=active` reports the runtime-PM core state; it is not a
measurement or guarantee of the controller's internal scan rate or multi-touch
quality. A hidden firmware mode that leaves runtime status active cannot currently
be detected by this adapter. Such devices should use minimum brightness until a
device-specific adapter and physical verification establish safe behavior.

There is no generic vendor-register write or guessed `enable`/`suspend` node. Further
adapters need driver identification, verified attribute semantics, a readable normal
state and reversible keep-awake control. A new device should be tested with the same
physical gestures at minimum brightness and backlight zero; injected Android touch
events bypass the controller and cannot validate it. Source review and matching
device firmware matter: similarly named sysfs files may have different effects.

Current coverage: simulated driver/display tests for held-awake operation, immediate
and delayed sleep, denied/ignored controls, partial writes, changing brightness,
system sleep and independent cleanup snapshots. Release build and lint pass. This
adapter has not yet been validated on a physical device with supported runtime PM;
no claim of universal black-screen multi-touch support is made.

## Honor 8 observations

The tested replacement-screen Honor 8 reports touch runtime power `unsupported`,
so this policy uses minimum brightness. The user also reproduced multi-touch losses
at normal brightness outside DroidPad and reported a previously broken, manually
replaced screen with imperfect grounding. Further tuning of that panel was stopped.
This does not establish a generic backlight/TP power problem on other devices.

Public hi3650 4.4.23 source has TP suspend calls in complete panel power-off handling,
but no direct TP suspend in the reviewed JDI brightness setter. Earlier input traces
reported approximately 10 ms frame intervals both lit and dark; these are event
intervals, not internal scan-rate measurements. The previous cursor-only backlight
test therefore must not be treated as proof of robust multi-touch operation.

References:

- [Linux power/control ABI](https://github.com/torvalds/linux/blob/v4.4/Documentation/ABI/testing/sysfs-devices-power)
- [JDI brightness setter and panel-off path](https://github.com/Huawei-Dev/android_kernel_huawei_hi3650-8/blob/e8a703491d6228fea2a74205f61ab87ab8482453/drivers/video/fbdev/hisi/dss/panel/mipi_jdi_R63452_5p2.c)
- [Huawei TP power handling](https://github.com/Huawei-Dev/android_kernel_huawei_hi3650-8/blob/e8a703491d6228fea2a74205f61ab87ab8482453/drivers/huawei_platform/touthscreen/huawei_touchscreen.c)
