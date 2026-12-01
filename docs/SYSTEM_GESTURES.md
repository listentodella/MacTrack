# System gestures while using the touch surface

With the menu hidden, the app consumes Android Back actions. Ordinary Android
apps cannot completely disable Home, the notification shade or protected edge
gestures. A visible hint indicates when those system edge gestures may still
respond. Volume keys show the menu, which restores normal Back behavior.

For a rooted/debug device, the optional helper can also disable Home, Recents,
Back, notifications and quick settings while the touch surface is active and
the menu is hidden. It uses a private StatusBar Binder token, not persistent
system settings. Show the menu, open settings, switch apps or leave the touch
surface to release the restrictions. Other full-control and sensor modes keep
their ordinary system behavior.

After installing the APK, connect the device through ADB and run on your computer:

```sh
adb devices
python3 tools/android/gesture_guard.py --serial YOUR_DEVICE_SERIAL
```

The standalone script is also included as `DroidPad-gesture-guard.py` in Releases.
It requires Python 3, ADB and a device supporting `su 0`. The app itself does not
request root or start privileged commands. Unrooted retail phones can continue
using the app's ordinary touch controls without this helper.

Run the script again after a phone reboot. To stop it explicitly:

```sh
python3 tools/android/gesture_guard.py --serial YOUR_DEVICE_SERIAL --stop
```

The helper accepts only small, regular lease files owned by the installed app,
from a live process with its UID. It checks open file descriptors and does not
follow final symlinks. Leases are renewed from the app's main thread and expire
after 1.2 seconds, so a crash or unresponsive UI releases navigation. The helper
also releases its Binder token when it stops; Android removes that token's
restrictions if the process is killed. It does not clear other apps' tokens.
