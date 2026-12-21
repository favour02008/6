# Favour Cast

Favour Cast is an Android screen-mirroring starter project for LG Smart TVs on the same Wi-Fi network.

## How the first version works
1. Install and open the Android app.
2. Tap **Start screen mirroring** and approve Android's system screen-capture prompt.
3. On the LG TV, open its web browser and visit the phone address shown in the app, ending in `:8080/tv`.
4. Keep both devices on the same Wi-Fi. Tap **Stop mirroring** when finished.

This version streams a live, reduced-resolution MJPEG preview over the local network. It does not save a recording. Android may block protected video and some apps from being captured. Screen capture always requires the user's explicit system permission.

## Build
Open this repository in CodeMagic as an Android project. The workflow runs `gradle assembleDebug` and collects `app/build/outputs/**/*.apk`.

## Requirements
- Android 8.0+ phone
- LG Smart TV with a web browser that can display MJPEG streams
- Both devices connected to the same local Wi-Fi network

## Current limitations
- TV discovery is manual: enter the URL displayed by the phone in the TV browser.
- MJPEG is a compatibility-first prototype; expect more network usage and latency than a hardware casting protocol.
- Audio is not streamed in this first version.
- The TV browser must support multipart MJPEG. Compatibility varies by webOS/TV model.
