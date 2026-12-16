# ScreenAsk — اسأل الشاشة

A Circle-to-Search style assistant for Android that sends what is on your screen to **Claude, Gemini or ChatGPT**, into the conversation you choose.

by **MHD Eyad Darkachli**

## Download

Get the latest APK from [Releases](https://github.com/kal429/ScreenAsk/releases/latest).

## What it does

1. On any screen, swipe up from the bottom with two fingers (Android's accessibility gesture), or tap the floating button, the Quick Settings tile, or hold both volume keys — whichever you pick in the app.
2. ScreenAsk shows a screenshot of that screen.
3. Optionally drag a box around the part you want, then resize it from its corners or move it; without a box the whole screen is used. You can type a message to go with it.
4. Tap Claude, Gemini or ChatGPT.
5. The first send to an app starts a new chat. Later sends go to that same chat for 24 hours, then a new chat starts.
6. With **Auto-send** on, ScreenAsk pastes the image, presses Send, and checks that it went out.
7. With **pop-up window** on, the AI app opens as a floating window (Samsung pop-up view) instead of full screen.

## Setup on the device

1. Install the APK from the latest release.
2. Settings › Accessibility › Installed apps › **ScreenAsk** › On. If the switch is greyed out, open App info › ⋮ › Allow restricted settings.
3. In ScreenAsk, tap **Choose how to open** and pick the two-finger swipe, the floating button or the volume keys.

Note: Gemini's chat screen runs inside the Google app (`com.google.android.googlequicksearchbox`), so auto-send watches that package for Gemini.

## Building

The APK is built by GitHub Actions on every push to `main` and published under **Releases**. To keep the same signing key between builds, add the repository secret `SIGNING_KEY` (base64 of the keystore).

## Notes

- Sending into the same chat reopens the AI app where it was left and pastes the image, so it relies on the app accepting a pasted image. Auto-send looks for the app's Send button by its label, so it can stop working if an app changes its layout.
- Screenshots are kept in the app's private cache for one hour, then deleted.

## License

MIT © 2026 MHD Eyad Darkachli
