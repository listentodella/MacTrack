# Gestures / 手势

1.3.0 的「音量键 → 手势设置」提供动作映射，设置立即保存。也可从应用设置进入。
Mac 仍无需安装配套软件；当前传输的是鼠标和键盘事件，并非苹果多点触控协议。

单指微调时，连续两次向同一方向挪动即可开始移动光标。短时间内的轻微偏移仍允许轻点，
抬手时的小幅晃动不会再推动光标。单指按住约 250 毫秒会进入拖拽，抬手即释放。
也可先轻点，再在 280 毫秒内于附近再次按下：移动这根手指，或加入另一根手指，
即可开始拖拽，无需再次等待长按。两次轻点后都直接抬手仍是双击。
拖拽中加入第二根手指时，第一根负责保持左键，第二根滑动用于选中文字或拖动物体。
第二根可抬起、换位置后继续滑动，第一根抬起即结束。拖拽中不会转成滚动或捏合；
加入第三根手指、移出触控区或打开菜单会取消拖拽并释放按键。
2026-12-04 已在 Raddy P1（Android 16）连接 Mac mini 的组合上，由用户实测确认
轻点后再次按住、用另一指滑动拖选可用。
在默认指针灵敏度下，慢滑每移动一个触屏像素，手机就发送一个鼠标位移单位。
快速滑动时增益逐渐提高，方便跨屏移动。

| 手势 | 默认动作 |
| --- | --- |
| 单指移动／轻点／轻点两下 | 指针／左键／双击 |
| 单指短暂停留后移动 | 拖拽，抬手释放 |
| 轻点后再次按住，加另一指滑动 | 保持左键拖拽，按住的第一指抬起即释放 |
| 双指轻点 | 右键；开启双指双击时等待 280 毫秒 |
| 双指上下滑动 | 纵向滚动，可关闭惯性 |
| 双指左右滑动 | 前进／后退；可改成横向滚动，或关闭 |
| 双指捏合 | 通过 Command +/- 分档缩放 |
| 双指轻点两下 | 100% 与放大两档之间切换 |
| 三指轻点 | Control+Command+D 查询指针处的字词 |
| 三／四指上滑 | Control+Up 调度中心 |
| 三／四指下滑 | Control+Down 当前应用全部窗口（App Exposé） |
| 三／四指左右滑动 | Control+Left/Right 切换桌面空间，可自行对调方向 |
| 四指张开 | F11 显示桌面 |
| 四指捏合 | 应用列表，需要配置下述 Mac 快捷键 |
| 三指拖移（默认关闭） | 移动三指按下鼠标左键，任意一指抬起即释放；开启后系统滑动使用四指 |
| 双指旋转（默认关闭） | 按旋转方向发送自定义快捷键；需先指定目标应用的快捷键 |
| 双指从触控区右边缘向内滑（默认关闭） | 通知中心，需要配置 Mac 快捷键 |

三指下滑在 1.2 中是显示桌面，1.3 的默认改为 App Exposé；可在映射列表中改回。
三指、四指、轻点点击、双指右键和自然滚动的原有设置现在也会应用到触控板。
三／四指触发距离按屏幕密度换算，可调整；鼠标和滚轮的小数位移会累计。

## 滚动、捏合与误触

同一组双指接触会锁定滚动、翻页、捏合或旋转的意图，避免中途切换动作。
横向滚动和浏览历史无法可靠地根据 Mac 当前内容自动判断，因此提供明确选择。
横向滚动通过 Shift + 滚轮发送，适用于支持这一操作的 Mac 应用，不修改蓝牙
描述符或要求重新配对。一次滚动锁定主方向，不提供对角线二维滚动。

惯性在抬手后逐渐衰减，最长 1.2 秒；再次触碰、取消触摸、显示菜单、切换应用
或蓝牙断开时停止。抬手前停顿不会继续滑动。滚动和快捷键输出串行处理，防止
Shift、Command 等修饰键与其他动作混在一起；取消时释放修饰键。

默认捏合要求两根手指都有明显移动，以减少手掌误触；可关闭此限制以允许固定
一根手指的捏合。区域外触点仍由触控区过滤；设备固件未上报的触点无法恢复。
三指拖移不会在抬起一指后变成双指滚动或单指点击，也不会自动保持拖拽锁定。

## Mac 快捷键

内置窗口动作依赖 macOS 的相应快捷键已开启，按键以美式布局发送。
应用列表和通知中心在不同系统版本中没有统一默认快捷键。请在
**系统设置 → 键盘 → 键盘快捷键** 中，给你的系统提供的对应项目分配：

- 应用列表／Launchpad：Control + Option + Command + L。
- 通知中心：Control + Option + Command + N。

如果系统没有对应项目、已有其他绑定，或某应用需要不同按键，可在 DroidPad
把该手势改成「自定义快捷键」或其他动作。DroidPad 不会自动修改 Mac 的设置。
旋转也是应用专属的快捷键映射，默认不分配按键，避免把浏览器的刷新等操作
误当成旋转。每转动约 18 度触发一次；实际旋转角度由 Mac 应用的命令决定。

## 与妙控触控板仍有的差异

双指双击是页面缩放切换，通常在 Chrome 中为 100% 与 125%；它不识别网页块，
不会记住各标签页原有比例，切换状态仅在 DroidPad 当前会话中记录。
查词调用系统查词快捷键，不等同于完整的苹果数据检测器事件。
捏合和旋转是离散命令，桌面切换没有随手指推进的动画。此版本没有原生智能
缩放、连续多点触控事件、Force Touch 压力感应或妙控板的硬件触感反馈。
前几项需要另行研究 Mac 接收端／原生协议，压力感应还需要相应硬件。

## English

Two small samples moving away from the touchdown point in the same direction
start pointer tracking. A brief drift still allows a tap, and a small lift-off
wobble is ignored for that tap. Holding for 250 ms starts a drag. At the default
sensitivity, slow tracking sends one mouse count per touch pixel. Faster strokes
progressively use the full pointer gain.

For tap-and-drag, tap then touch down nearby again within 280 ms; move that
finger or add a second finger to start dragging without the hold delay. Two
quick taps still double-click. During a drag, the first finger holds the button
and a second finger controls movement. Lift and reposition the second finger to
continue; lifting the first releases the button. Adding a third finger, leaving
the touch area or opening the menu cancels and releases the drag.

Open **Gesture settings** from the volume-key menu. Bindings save immediately.
Three/four-finger up opens Mission Control; down opens App Exposé (changed from
Show Desktop in 1.2); left/right switches Spaces. Four-finger spread shows the
desktop. Optional three-finger dragging reserves system swipes for four fingers
and releases on the first lifted contact. Three-finger tap sends Look Up.

Choose horizontal scrolling **or** browser history for two-finger sideways
movement. Horizontal output uses Shift + wheel for compatibility with existing
pairings and depends on the receiving app. Scrolls lock their dominant axis;
diagonal two-axis scrolling is not implemented. Inertia is bounded, cancels on
new contact/background/menu/disconnect, and retains fractional wheel movement.

Two-finger double tap toggles page zoom (100% / two steps larger), not native
content-aware Smart Zoom. Enabling it delays single right-click by 280 ms.
Pinch keeps its conservative two-moving-fingers filter by default; it can be
disabled. Rotation and a swipe inward from the right edge of the current touch
area are opt-in. Every named gesture can be rebound, disabled or assigned a
custom keyboard chord. Rotation has no default action.

Assign Control+Option+Command+L to the app launcher and Control+Option+Command+N
to Notification Center in macOS Keyboard Shortcuts where your system provides
these actions, or customize the DroidPad bindings to match your Mac. Standard
window shortcuts must also be enabled. This does not install software on Mac.

Native continuous pinch/rotation, content-aware Smart Zoom, finger-controlled
system animations, Apple data-detector events and Force Touch remain outside
the standard mouse/keyboard transport used here. These limitations are displayed
in the app rather than represented as working native gestures.

### Brief three-finger contact loss

If one contact disappears and the same three touch IDs return within 80 ms before
a swipe has fired, the detector starts measuring a new swipe from the restored
positions. All three must then move through the normal threshold. Missing contacts
are never synthesized. Late returns, two lost contacts, changed IDs, cancellation,
three-finger drag and already-triggered gestures do not resume. This helps
controllers with brief contact interruptions without generating duplicate shortcuts.

三指滑动尚未触发时，如果只丢失一指且同组三指在 80 毫秒内恢复，会从恢复位置重新
计算滑动；仍须真实三指共同移动达到原有距离。不会把两指补算成三指，也不会重复
执行已经触发的切换。持续掉点、较长时间离屏或三指拖移不使用此恢复逻辑。
