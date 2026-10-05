HANDOFF — Element X free-draw fork (context merged from the CLI session)

Sessions
- Discord (original): @session:default/20261005_205224_f16920f7 "Fork Element X Android for photo drawing"
- CLI (this): pairing, on-device testing, root cause, build/ship.
Fork repo: /tmp/exa  (WARNING: /tmp — wiped on reboot. Move it if you want it kept.)
Git: branch develop, HEAD b95e6cdf "Element X fork: free-draw annotation + strokes persist outside draw mode"
APK: /home/dark/elementx-builds/elementx-draw-arm64-release.apk
  sha256 c5ec39dd35aaa685ed64d3b1f92221fb632988e09c0f8630282bb35e55a238d7
  arm64-v8a, io.element.android.x 26.09.4, debug-key signed -> installs over the existing app, keeps login.
  Download over LAN: http://192.168.0.44:8899/elementx-draw-arm64-release.apk (local server running; ask to stop it).

STATE — verified on hardware
- Draw mode works: brush size/colour, undo, clear; strokes rasterise into the export.
- FIX applied and confirmed: strokes are now rendered in BOTH draw and crop modes, so the drawing stays
  visible when leaving Draw (previously isDrawMode-gated; matches the user's "drawing not persistent" report).
- End-to-end send verified on the GALLERY path: picked a photo, drew a house (red roof, blue windows,
  black door, sun, tree), saved, sent; read receipt at 23:29; screenshot check confirmed the marks are in
  the sent image.
- adb control works fully (input tap/swipe/keyevent + uiautomator dumps + screencap). Pixel 7 Pro.

STILL BROKEN — camera path (the user's actual requirement)
- Repro: take photo -> confirm -> crop screen -> Draw -> draw -> Crop -> Save -> "We encountered an issue".
- Exception: java.io.FileNotFoundException ENOENT from ContentResolver.openInputStream in exportEdits,
  at the FIRST read (EXIF read; my "EXIF read OK" probe never printed).
- Failing uri pinned: content://io.element.android.x.fileprovider/cache/photo.jpg (mime image/jpeg).
- Root cause: camera output goes through ActivityResultContracts.TakePicture() to a FileProvider temp uri
  built from File(cacheDir, "photo.jpg"), which DefaultPickerProvider NEVER creates. TakePicture's known
  quirk (issuetracker 162643544) + non-stock camera = the file is never written there. This phone uses the
  GrapheneOS camera app. Element upstream #4094 is exactly this -> closed "Replaced by #5048" (feature
  request for a Signal-style in-app camera).
- NOT the pen patch: counterfactual rotate-only with strokes=[] fails identically (3 failure samples logged,
  one with strokes=[]).
- Fix options (not yet implemented): (a) in-app CameraX camera (CameraX already a dependency for QR scan) —
  matches upstream #5048; (b) pre-create the temp file / use a correct output uri; (c) a stock-camera-only
  workaround is not acceptable.

HOW TO CONTINUE
- Reconnect adb (pairing is saved, no 6-digit code needed): adb mdns services, then adb connect <ip:port>
  (port changes on restart). env: source ~/.hermes/scripts/android-env.sh
- Build: cd /tmp/exa && ./gradlew :app:assembleFdroidRelease --offline  (~5 min)
- Install over existing: adb install -r -d app/build/outputs/apk/fdroid/release/app-fdroid-arm64-v8a-release.apk
- The build is R8-obfuscated and Timber does NOT reach logcat -> instrument with android.util.Log.e("EXDEBUG", ...).
- Driving the UI: adb shell input swipe x1 y1 x2 y2 500 = one stroke; batch many in one script to draw.
- Full technical detail is in the skill `elementx-android-fork-build`.
