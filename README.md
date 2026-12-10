# PhoneKB

**An Arabic-first Android keyboard that types on your Windows PC.**

Whatever you type on the phone appears in the focused window on the computer, over the same Wi-Fi network. No cable, no internet connection, and no account to sign in to.

`Android 7.0+ (API 24)` · `Windows 10/11 x64` · `Java` · `Go`

| <img src="docs/screenshots/01-arabic-layout.png" width="215"> | <img src="docs/screenshots/02-english-pc-mode.png" width="215"> | <img src="docs/screenshots/03-arabic-number-row.png" width="215"> | <img src="docs/screenshots/05-settings.png" width="215"> |
|:--:|:--:|:--:|:--:|
| Arabic layout | English mode with the PC cursor | Number row | Settings |

## What it is

PhoneKB is an Android input method (IME), so it replaces the phone's own keyboard. The difference is that the letters are not typed on the phone: each key is sent to the computer and appears where the cursor is.

It was built for one specific case. Someone works on a PC and wants to type Arabic quickly, but the Arabic keyboard on the phone cannot send text to the computer, and the Windows Arabic layout is uncomfortable. Here the phone itself becomes the keyboard.

## What it does

- **Full Arabic layout plus English**, switched with one tap or a long press on the space bar.
- **Types into the PC, not the phone.** Any program open on the computer receives the characters.
- **A PC key strip above the keyboard:** arrow keys, cut/copy/paste, undo/redo.
- **Clipboard both ways:** copy on the phone and paste on the PC, copy on the PC and paste on the phone.
- **Pair once**, with a QR code or a 6-digit code. The phone remembers the computer afterwards.
- **Detailed settings:** keyboard height, light/dark theme, board colour and opacity, font size, key corner radius, number row, long-press delay, backspace speed, auto-space, suggestions, haptics and sound, clipboard sync, settings export and import, and clearing the saved words.
- **Entirely local:** no server, no cloud, no login.

## Requirements

- An Android phone running **7.0 (API 24)** or newer.
- A PC running **Windows 10 or 11, 64-bit**.
- Both devices on the **same Wi-Fi network** (not a guest network).
- These ports open on the PC: **TCP 48222** for typing, and **UDP 48221** for finding the computer on the network.

## Install (once)

**1) The app on the phone**

Download `PhoneKB-v6.1.apk` from the [Releases](../../releases/latest) page and install it. Android will ask you to allow installs from unknown sources, because the app is not on Google Play.

**2) The program on the PC**

Download `PhoneKB-receiver-6.0-win64.zip` from the same page, unzip it into a permanent folder such as `C:\PhoneKB` (not from inside the zip file), and run `phonekb-receiver.exe`.

- **The first time you run it, Windows asks about the firewall: tick Private networks and click Allow access.** If the prompt does not appear, open the status page from the program's tray icon and check the Firewall line.
- The program sits in the system tray next to the clock. From there you can get a new pairing code, open the status page, unpair phones, start it with Windows, or close it.

**3) Pairing**

- A page opens in the browser with a QR code and a 6-digit code.
- On the phone: open the PhoneKB app, tap **Scan QR**, and point it at the code (or type the 6 digits).
- Enable the keyboard: Settings → System → Languages & input → On-screen keyboards → turn on **PhoneKB**. After that, pick it from the keyboard switcher anywhere you can type.
- Open Notepad on the PC and press any key on the phone.

**Checking the files** (optional, but it confirms that what you downloaded is what was built from this code):

```
PhoneKB-v6.1.apk                  sha256 1e672cb9464a010d4f7a9e2a1c45d7649dea77ef8a3e988dc7c15db6e4542635
PhoneKB-receiver-6.0-win64.zip    sha256 5d6efd341e57108b3a3b6c41d3398264fd021a374e88b3f5b0a5542aab519e77
```

## Build from source

### Android app

You need **JDK 17**, the **Android SDK** (compileSdk 35) and **Gradle 8.7** (the project uses AGP 8.5.2).

```bash
cd android
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
gradle assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`.

Signing: the build script reads `~/and/keys/keystore.properties` if that file exists. Without it the build still runs and produces an unsigned APK. **The signing key is not in this repository** (on purpose), so a build of your own cannot update an app installed from the release; it installs next to it as a separate app.

### Windows receiver

You need **Go 1.26** or newer (`go.mod` declares `go 1.26.0`).

```bash
cd receiver
GOOS=windows GOARCH=amd64 go build -ldflags "-s -w -H windowsgui" -o phonekb-receiver.exe .
```

A Linux build, for testing and for running the tests (it does not type into anything):

```bash
cd receiver
go build -o phonekb-receiver-linux .
./phonekb-receiver-linux -tcp 48222 -udp 48221 -state paired.json
```

### Developer tools in `dev/`

- `dev/tests/` — connection tests. They run the real phone-side class (`PhoneKbClient`) on the JVM against a Linux build of the receiver, and cover pairing, sending, the clipboard in both directions, restarts and unpairing.
- `dev/harness/` — a harness that renders the keyboard layout without a phone (Paparazzi) and writes images for review.

These scripts contain absolute paths from the author's machine, so they are a starting point for a developer rather than a command to run exactly as they are.

## Known limits

Plainly, so you know what you are getting:

- **The PC side is new and still being tested.** It has been built and tested on Windows 10 and Windows 11 (64-bit) only. It has not been tested on Windows on ARM, macOS or Linux.
- **Speed depends on the network.** There is no guaranteed latency figure. On good Wi-Fi it feels close to a normal keyboard; on a weak network you will notice a delay.
- **Windows running as administrator:** Windows blocks an ordinary program from sending keystrokes to a window running as administrator. If you need to type into such a window, run the receiver as administrator too. That is a Windows rule, not a fault in this program.
- **Corporate and hotel networks** that stop devices from seeing each other: the phone will not find the PC. Try another network or a hotspot from the phone.
- **No automatic updates.** Each new version is a manual download from the Releases page.
- **The Arabic layout** has the letters and the diacritics on long-press, but it is not a full Arabic keyboard with every feature commercial keyboards have (no Arabic spell check, for example).

## Privacy

- No internet and no server: text travels only between the phone and the PC, on the local network.
- Pairing uses a one-time code and the phone keeps the token. The computer stores only its hash (`%LOCALAPPDATA%\PhoneKB\paired.json`), not the token itself.
- No analytics, no ads, no data collection.
- Saved words are stored on the phone, and you can clear them from the settings.

## Repository layout

```
android/     Android app (Java + Gradle), v6.1
receiver/    Windows receiver (Go), v6.0
dev/         developer tools: connection tests and the layout render harness
docs/        app screenshots
```

## Licence

There is no licence file in this repository, and the rights stay with the repository owner. The code is published here so it can be read and learned from. If you want to reuse it or build on it in your own project, ask the owner first.

---

## بالعربي

<div dir="rtl">

**PhoneKB** كيبورد أندرويد عربي بيكتب على كمبيوتر ويندوز عن طريق نفس شبكة الواي فاي. اللي بتكتبه على التليفون بيظهر في النافذة المفتوحة على الكمبيوتر، من غير كابل ولا إنترنت ولا حساب بتسجّل بيه.

- تخطيط عربي كامل مع إنجليزي، والتبديل بضغطة أو بمسافة طويلة.
- شريط مفاتيح للكمبيوتر (أسهم، قص/نسخ/لصق، تراجع/إعادة) والحافظة في الاتجاهين.
- اقتران مرة واحدة بكود QR أو بكود من 6 أرقام.
- إعدادات مفصّلة، ومحلي بالكامل: مفيش سيرفر ولا سحابة.

المطلوب: أندرويد 7.0 أو أحدث، وويندوز 10 أو 11 (64-bit)، والجهازين على نفس الشبكة. نزّل الـ APK وبرنامج الكمبيوتر من صفحة الإصدارات، وعلّم على Private networks لما ويندوز يسأل عن الفايروول.

برنامج الكمبيوتر جديد ولسه بيتجرّب على ويندوز 10 و 11 (64-bit) بس. التفاصيل والحدود المعروفة فوق في قسم Known limits، والحقوق محفوظة لصاحب الريبو.

</div>
