# ScreenAsk — اسأل الشاشة

A Circle-to-Search style assistant for Android that sends what is on your screen to **Claude, Gemini or ChatGPT**, into the conversation you choose.

by **MHD Eyad Darkachli**

## Download

Get the latest APK from [Releases](https://github.com/kal429/ScreenAsk/releases/latest).

## What it does

1. On any screen, tap the floating ScreenAsk accessibility button (or long-press home, if your device sends that to the assistant app).
2. ScreenAsk shows a screenshot of that screen.
3. Optionally draw a circle around the part you want; otherwise the whole screen is used.
4. Tap Claude, Gemini or ChatGPT.
5. The first send to an app starts a new chat. Later sends go to that same chat for 24 hours, then a new chat starts. You can also start a new chat at any time.
6. With **Auto-send** on, ScreenAsk pastes the image and presses Send for you.

## Setup on the device

1. Install the APK from the latest release.
2. Settings › Accessibility › Installed apps › **ScreenAsk** › On. If the switch is greyed out, open App info › ⋮ › Allow restricted settings.
3. Optional: Settings › Apps › Choose default apps › Digital assistant app › **ScreenAsk**, and turn on **Use screenshot**. On some Samsung models the home long-press only opens Circle to Search, so the floating button is the main trigger.

## Building

The APK is built by GitHub Actions on every push to `main` and published under **Releases**. To keep the same signing key between builds, add the repository secret `SIGNING_KEY` (base64 of the keystore).

## Notes

- Sending into the same chat reopens the AI app where it was left and pastes the image, so it relies on the app accepting a pasted image. Auto-send looks for the app's Send button by its label, so it can stop working if an app changes its layout.
- Screenshots are kept in the app's private cache for one hour, then deleted.

## License

MIT © 2026 MHD Eyad Darkachli
