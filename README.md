# Favour Cast

Android screen mirroring to TVs on the same local Wi-Fi network, with best-effort LG webOS remote browser launch.

## Connect
1. Connect the phone/tablet and TV to the same Wi-Fi.
2. Open Favour Cast and select your discovered TV.
3. Allow Android screen capture and the audio permission request.
4. Favour Cast attempts to open the TV browser receiver automatically on supported LG webOS TVs.

## Audio and compatibility
- Audio capture uses Android AudioPlaybackCapture (Android 10/API 29 or newer) and requires the user to grant RECORD_AUDIO permission.
- Android only allows playback capture from apps that permit it. Some apps, protected media, calls, and certain audio usages cannot be captured.
- The receiver plays captured PCM audio in the TV browser. Browser autoplay policies or TV browser support may require user interaction and can affect playback.
- Older Android versions can continue screen video mirroring but do not support this audio capture path.
- Screen capture permission is required for every session.
- LG webOS remote launch is best-effort and may require pairing approval.

## Build
Open this repository in CodeMagic as an Android project and build the debug APK using the repository workflow.
