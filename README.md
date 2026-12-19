# RADBA

Control your projector or Android TV from your phone over Wi-Fi — no app needed on the projector.

With RADBA you can see the projector screen live on your phone, use it like a remote, type from your phone keyboard, open apps, manage files, and check how the device is doing.

[⬇️ Download the latest version](https://github.com/theagaze/RADBA/releases/latest) (file: **RADBA-2.8.apk**) · Works on Android 7.0+ phones

## What it’s for

A lot of cheap projectors and Android TVs come with a clunky remote, no keyboard, and random lag. RADBA turns your phone into a simple, full remote for them: live screen view, navigation buttons, easy typing, app and file control, and device health — all over your local Wi-Fi. Nothing needs to be installed on the projector or TV.

## What you can do

- **Home** — see the projector screen live on your phone; use on-screen controls (arrows, OK, Back, Home, Menu, play/pause); type from your phone; control volume and brightness (including a night mode); quick shortcuts to your favorite apps; turn the screen off and back on.
- **Apps** — browse installed apps, open them, mark favorites, reorder your favorites, force stop, or uninstall.
- **Files** — browse the device storage, send and receive files between your phone and the projector, create folders, rename, copy, move, delete, and install app files (APK).
- **Performance** — see how the device is doing (processor, memory, storage, device info, running apps) and free up memory when needed.
- **Lifespan** — tools to help your projector last longer: adjust the screen light, protect it from heat, reduce strain, see usage hours, and safely clean background apps. Some of these options need extra permission on the projector (optional).
- **Image** — adjust brightness, colors, contrast, and a warm/comfort filter. Some options need extra permission on the projector (optional).
- **Settings** — connect and pair with the projector, choose live picture quality, image fixes, and an error log you can copy/share to help with troubleshooting.
- **Terminal** — an advanced command area for people who need it.
- **Languages** — Portuguese, English, Spanish, and German (follows your phone language).

> Most things work out of the box. A few advanced options ask for extra permission on the projector (optional).

## How to connect to your projector or Android TV

**Before you start:** make sure your phone and the projector/TV are on the **same Wi-Fi network**, and install RADBA on your phone.

### Android 11 or newer (recommended)

1. On the projector/TV, open **Developer options** and turn on **Wireless debugging**.
   - Tip to unlock Developer options: go to **Settings > Device Preferences > About** and tap **Build** **7 times**.
2. Tap **Pair device with pairing code**. You’ll see an address and a 6-digit code.
3. In RADBA, go to **More > Settings > Pair**, enter the address and code, then tap **Pair**.
4. Back on the projector’s wireless debugging screen, note the **main address** shown there.
5. In RADBA, enter that address in Settings, tap **Save**, then **Reconnect**.
6. If the projector/TV asks to allow the connection, accept it.

That’s it — the **Home** tab will show the live screen.

### Older devices

1. Turn on debugging in the projector/TV developer options.
2. In RADBA, enter the device address shown on the projector and tap **Save/Reconnect**. If a prompt appears on the device, accept it.

### If it won’t connect

- Make sure both devices are on the **same Wi-Fi network**.
- Check that you accepted the permission prompt **on the projector/TV screen**.
- The device address can change. Check the address on the projector and tap **Reconnect**.
- Tip: setting a fixed address for the projector in your router can save you from retyping it.

## Download

Get the latest version from the [Releases](https://github.com/theagaze/RADBA/releases/latest) page (file: **RADBA-2.8.apk**), copy it to your phone, and open it to install.

## Credits

- [scrcpy](https://github.com/Genymobile/scrcpy) — screen mirroring and control
- [libadb-android](https://github.com/MuntashirAkon/libadb-android) — device connection
- [sun-security-android](https://github.com/MuntashirAkon/sun-security-android) — connection security support
- [Conscrypt](https://github.com/google/conscrypt) — security used for pairing
- [AndroidX Compose and Material 3](https://github.com/androidx/androidx) — app interface
- [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines) — background tasks
- [Poppins](https://github.com/google/fonts/tree/main/ofl/poppins) — app font (Indian Type Foundry, via Google Fonts)
- [MaterialYouNewTab](https://github.com/prem-k-r/MaterialYouNewTab) — color/theme inspiration
