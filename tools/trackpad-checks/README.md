# Isolated trackpad logic checks

Run from the repository root:

```sh
python3 tools/trackpad-checks/run.py --gradle-home /path/to/gradle-8.13
```

Alternatively set `GRADLE_HOME`, or install `kotlinc` on PATH. A JDK is required;
`JAVA_HOME` is honored. The runner builds in a temporary directory and removes
the generated jar when finished.

There are 87 gesture cases, 24 area/contact cases and 8 idle-report cases. The
runner compiles the production Kotlin files, not copies of their behavior.
`AndroidOs.kt` and `MotionEvent.kt` substitute only the Android event/timer calls
needed by those cases. They are isolated from the app and Gradle JUnit tests.
They do not validate real Android event dispatch, Bluetooth transport, display
latency or OEM palm rejection. See `docs/TOUCH_SURFACE.md` for device evidence.

Gesture checks include per-report pointer micro-steps, Honor 8 tap jitter, lift-off, the tap-to-drag boundary,
tap-then-hold dragging, a held anchor plus a moving/repositioned finger, stable
pointer IDs, anchor release and cancellation,
fractional reversals, four-finger directions/pinch/spread, optional three-finger
drag, first-lift release, gesture-count transitions, fractional wheel movement,
horizontal/history arbitration, bounded inertia, double-tap/right-click arbitration,
rotation, right-edge priority, settings and cancellation. Actions runs these checks
after the Gradle unit tests and before publishing an APK.
