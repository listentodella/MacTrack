# Touch surface on phones and tablets

The simplified touch surface supports a full-screen area on phones and a smaller
area on tablets. On a large device, placing the area next to a screen edge lets
you rest your palm on the desk. Press either volume key to show the menu, then
open **Area settings → Touch area** to choose
full screen, center or a corner, then drag the preview or its corners to adjust
position and size. The sliders also work without dragging. Done saves changes;
Cancel discards them.

<img src="images/touch-area-prototype.png" alt="Touch area editor with corner presets and size/position sliders" width="360" />

Editor screenshot from the Android 15 device prototype used for validation.
This contribution adds English resources and updates the compatibility hint.

The default area is full screen below 600 dp smallest width and bottom right
(40% width, 45% height) on larger screens. Existing area preferences are retained.
With the menu hidden, the full-screen preset uses the entire window up to any
display cutout. Opening the menu reserves room for the controls and system bars.
Custom areas use fractions of the available space and reserve navigation edges
unless system gesture protection is active. On rotation, bottom right stays
bottom right. Startup and pairing follow the system orientation. Once the host is
ready for input and DroidPad is in front, the trackpad opens in immersive landscape
by default, even with system auto-rotate disabled. It supports both landscape directions. Turn
off **Use landscape orientation** under **Area settings → Touch area** to
follow system rotation and its lock. This preference is saved with Done;
Cancel leaves it unchanged. It applies only to the trackpad activity and does
not change Android's rotation settings. Unsaved editor changes survive
rotation; active touch sequences are canceled when geometry changes.

**Full controls** opens the existing trackpad/keyboard/sensor interface.
**Touch surface** returns to the simplified interface. **Home** returns to the
Android launcher.

The menu is hidden on entry and when returning from another app, giving its
space back to the touch surface. Either volume key toggles it without changing
phone volume; a held key toggles once. Showing or hiding it cancels the current
touch sequence before resizing the surface. Sensor mouse modes in **Full
controls** retain their volume-key click and drag actions.

## Input and brightness

Contacts that start outside the selected area never join its gestures, even if
they move inside later. A finger added inside can work while another contact
remains outside. Moving an active finger out ends the gesture and releases a
drag. This is position-based filtering, not palm-shape detection.

Device firmware or Android may suppress a large palm before the app receives
any events. The app cannot restore missing touch data. Resting the palm on the
desk avoids that limitation; no root access or device-specific driver changes
are required by the touch-area feature. The built-in
[system gesture protection](SYSTEM_GESTURES.md) setup can suppress Android navigation
on supported Android 11+ devices without root until the menu is shown. Without it, the app consumes Back
while the menu is hidden, but Android may still handle protected edge gestures.

The minimum-brightness option changes only this window. Showing the menu, editing settings,
opening full controls, returning Home or switching apps returns brightness to
system control. The screen remains on at the lowest brightness Android allows;
this is not screen-off input.

## Configurable gestures

Version 1.3 adds **Gesture settings** to the volume-key menu. See
[defaults, scrolling, dragging, Mac shortcuts and remaining limits](GESTURES.md).
All bindings and recognition options are saved on change. Three-finger down now
opens App Exposé by default; choose Show Desktop in the mapping list to restore
the old behavior. Four-finger spread shows the desktop.

## Browser gestures

- Two fingers right: back (`Cmd+[`); left: forward (`Cmd+]`). Commits once on
  release. Short or canceled swipes do not navigate.
- Both fingers apart/together: zoom in/out (`Cmd+=` / `Cmd+-`) in discrete steps.
  Both fingers must move to reject a resting contact plus one moving finger.
- Vertical two-finger scrolling and stationary two-finger right-click remain
  available. Intent locks during a gesture so scrolling cannot turn into back.

These are Mac shortcuts for the active app, not Apple multitouch events.
Browser history must exist for navigation. Zoom changes page scale in steps,
not a continuous, finger-centered native pinch. Both features can be disabled
under **Gestures and power**.

## Delay after idle

If motion is responsive during a continuous swipe but slow after a pause,
enable **Reduce delay after idle**. This is off by default because benefit and
power cost vary by Android Bluetooth controller and host.

While the touch surface is focused and connected, idle mouse reports keep the
link active. They carry zero X/Y/wheel and the current button state, so they do
not move the pointer, scroll or release a drag. Normal mouse traffic suppresses
extra reports. The foreground timer stops in settings, full controls, Home,
other apps or after disconnection. It uses additional Bluetooth power while
active. No Bluetooth system configuration or HID descriptor is changed.

## Compatibility and evidence

The minimum is Android 8.0 (API 26). Android 8 uses an experimental BLE HID transport with peripheral advertising; Android 9+ retains classic HID Device. See [Android 8 compatibility](ANDROID_8.md).
The device still needs Bluetooth HID Device support and normal Bluetooth
permissions. OEM system gestures may intercept fingers before the app sees
them; configure those using the system settings on the particular device.

Manual testing of the device prototype used a Lenovo TB710FU on Android 15 and
a Mac mini. The user confirmed browser navigation/zoom and improved initial
pointer response after 5–10 seconds idle. Four rotations, outside/inside input,
preview editing, cancellation, brightness restoration and a temporary phone
viewport were checked. A simulated phone viewport is not a second tested phone.

The portable 1.1.1 build was also installed on a Raddy P1 running Android 16.
Bluetooth HID connection, Chinese UI, the default full phone touch area,
landscape entry with system auto-rotate off, saved orientation choices and
returning to the portrait launcher with system brightness control were checked.
These checks do not measure end-to-end gesture latency on that phone.

On the same phone, 1.1.2 verified hidden controls on entry, both volume keys,
one toggle per long press, unchanged phone audio volume, settings access and
brightness restoration. Hiding the menu increased the available touch area
by 27.5% in its landscape layout.

The 1.1.3 optional system gesture helper was checked on that debug phone:
swipes from all four edges kept the touchpad active; showing the menu restored
notification shade and Home gestures. Suspending the app's main thread
released the restrictions in about 1.2 seconds, and killing the helper released
them immediately through Binder token cleanup.

For four pause/swipe trials per setting, the interval from outgoing HID ACL to
the controller completion notification was 15.779–243.413 ms with idle protection
off, and 4.934–19.364 ms with it on. Controller notifications may be batched;
these are not end-to-end touch-to-display measurements or universal guarantees.
Other hardware, Android versions and hosts still need physical testing.

This contribution excludes the prototype's optional root helper and its
Lenovo-specific touch-driver mode. The app works without that helper or the
separate optional system gesture helper. English and Simplified Chinese
resources are provided.

## Development checks

```sh
./gradlew testReleaseUnitTest assembleRelease
python3 tools/trackpad-checks/run.py --gradle-home /path/to/gradle-8.13
```

The standard JUnit suite covers area geometry, per-contact filtering and idle
mouse state. The standalone host harness runs the production gesture detector
with small, isolated Android event/timer substitutes; it covers pointer startup,
movement remainder, navigation, conservative pinch, drag cancellation, outside
contacts, rotation geometry and idle reports. It accepts `kotlinc` on PATH or
`GRADLE_HOME` instead of `--gradle-home`. These substitutes are never packaged in
the app or placed on the standard JUnit classpath.
