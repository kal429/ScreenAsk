# ScreenAsk — اسأل الشاشة

A Circle-to-Search style assistant for Android that sends what is on your screen to **Claude, Gemini or ChatGPT**, into the conversation you choose.

by **MHD Eyad Darkachli**

## Download

Get the latest APK from [Releases](https://github.com/kal429/ScreenAsk/releases/latest).

## What it does

1. Long-press the home button or navigation handle on any screen.
2. ScreenAsk shows a screenshot of that screen.
3. Optionally draw a circle around the part you want; otherwise the whole screen is used.
4. Tap a destination (for example *General*, *COE 241*). Each destination is an AI app plus an optional conversation link.
5. The conversation opens with the image. With **Auto-send** on, ScreenAsk pastes it and presses Send for you.

## Setup on the device

1. Install the APK from the latest release.
2. Settings › Apps › Choose default apps › Digital assistant app › Device assistance app › **ScreenAsk**.
3. On the same page, turn on **Use screenshot**.
4. Turn off Circle to Search so the long-press reaches ScreenAsk.
5. Optional: Settings › Accessibility › Installed apps › **ScreenAsk Auto-send**. If the switch is greyed out, open App info › ⋮ › Allow restricted settings.

## Adding a conversation

Open the conversation in Claude, Gemini or ChatGPT, share its link, and pick ScreenAsk (or copy the link and use **Paste link**). Leave the link empty to start a new chat each time.

## Building

The APK is built by GitHub Actions on every push to `main` and published under **Releases**. To keep the same signing key between builds, add the repository secret `SIGNING_KEY` (base64 of the keystore).

## Notes

- Sending into an existing conversation relies on the AI app opening its own conversation links and accepting a pasted image. Auto-send looks for the app's Send button by its label, so it can stop working if an app changes its layout.
- Screenshots are kept in the app's private cache for one hour, then deleted.

## License

MIT © 2026 MHD Eyad Darkachli
