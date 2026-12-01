# Wireless setup dependencies

DroidPad includes LibADB Android 3.1.1 (Apache-2.0 option and its BSD/MIT notices),
SPAKE2 Android 2.2.1 (LGPL-3.0), Bouncy Castle 1.81 (MIT) and Conscrypt 2.10.0
(Apache-2.0 and bundled notices). License texts are included in the APK under
`assets/licenses/`. Existing AndroidX dependencies retain their upstream licenses.

Corresponding source for LibADB and SPAKE2 is supplied in `sources/`, including
SPAKE2's C submodule at `0d15933e5ba3e662cb01245a7ac0dc9fca3eac31`. The application
source and build scripts are public under the repository's MIT license. You may
modify and relink the LGPL library, and reverse engineer for debugging those
modifications. These permissions are not restricted by DroidPad.

To rebuild, use JDK 17, Android SDK 36 and `./gradlew assembleDebug`. This produces
an APK signed with your own debug key. To replace the library, build a modified
SPAKE2 AAR from the supplied source using Android SDK/NDK and CMake, then replace
the transitive dependency with that AAR in `app/build.gradle.kts`. A differently
signed APK needs a separate application ID or an uninstall of the official APK
before installation; no vendor keys or device unlocking are required.

Upstream sources:

- https://github.com/MuntashirAkon/libadb-android/tree/3.1.1
- https://github.com/MuntashirAkon/spake2-java/tree/2.2.1
- https://github.com/bcgit/bc-java/tree/r1rv81
- https://github.com/google/conscrypt

`LocalPairing.java` adds bounded IO and a loopback-only transport using LibADB's
pairing primitives; LibADB itself is unmodified. It does not log pairing codes,
private keys or peer identities. RSA identities live in Android's private
`noBackupFilesDir` and are excluded from backup and transfer.
