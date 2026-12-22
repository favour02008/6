# Favour Cast

Favour Cast is an Android screen-sharing prototype for TVs on the same local Wi-Fi network, with a best-effort one-tap connection attempt for LG webOS TVs.

## Connect
1. Turn on the TV and connect it and the Android device to the same Wi-Fi network.
2. Open Favour Cast. It automatically searches for DLNA / UPnP devices and displays the names it can identify.
3. Tap **Connect** beside your TV.
4. Approve Android's screen-capture prompt. On supported LG webOS TVs, Favour Cast also attempts to open the TV browser to the phone's local receiver address. The TV may ask you to approve the app's remote connection.
5. If remote browser launch is not supported or is declined, use the fallback address displayed in the app.

## Important compatibility notes
- Automatic discovery identifies DLNA / UPnP devices. This does not prove that a TV supports remote browser launch.
- Remote browser launch uses LG webOS's local SSAP WebSocket interface and is best-effort. Firmware, network isolation, TV settings, and pairing approval can prevent it from working.
- The current receiver streams screen video as MJPEG. **System audio is not streamed in this version.**
- Android always requires the user to approve screen capture. Protected video and some apps may block capture.
- This is not native Miracast and does not guarantee compatibility with every LG or other-brand TV.

## Build
Open this repository in CodeMagic as an Android project. The workflow runs `gradle assembleDebug` and collects `app/build/outputs/**/*.apk`.
