<div dir="rtl">

# PhoneKB

**كيبورد عربي على الموبايل، بيكتب على الكمبيوتر.**

اللي بتكتبه على تليفونك بيظهر في النافذة المفتوحة على الكمبيوتر، عن طريق نفس شبكة الواي فاي. مفيش كابل، مفيش إنترنت، ومفيش حساب بتسجّل بيه.

`Android 7.0+` · `Windows 10/11 (64-bit)` · `Java` · `Go`

| <img src="docs/screenshots/01-arabic-layout.png" width="215"> | <img src="docs/screenshots/02-english-pc-mode.png" width="215"> | <img src="docs/screenshots/03-arabic-number-row.png" width="215"> | <img src="docs/screenshots/05-settings.png" width="215"> |
|:--:|:--:|:--:|:--:|
| التخطيط العربي | الوضع الإنجليزي مع مؤشر الكمبيوتر | سطر الأرقام | الإعدادات |

## إيه ده؟

كيبورد أندرويد (IME) بديل لكيبورد التليفون، عربي أولًا. الفرق إن الحروف مش بتتكتب على التليفون: بتتبعت للكمبيوتر وتظهر في المكان اللي المؤشر فيه.

اتعمل عشان حالة معيّنة: حد بيشتغل على الكمبيوتر وعايز يكتب عربي بسرعة، والكيبورد العربي على الموبايل مش بيتبعت للكمبيوتر، والكيبورد العربي على ويندوز مش مريح. هنا الموبايل نفسه بيبقى الكيبورد.

## إيه اللي بيعمله

- **تخطيط عربي كامل** + إنجليزي، والتبديل بينهم بضغطة (أو بمسافة طويلة).
- **بيكتب على الكمبيوتر**، مش على التليفون. أي برنامج مفتوح على الكمبيوتر بيستقبل الحروف.
- **شريط مفاتيح الكمبيوتر** فوق اللوحة: أسهم، قص/نسخ/لصق، تراجع/إعادة.
- **الحافظة في الاتجاهين**: انسخ على التليفون والصق على الكمبيوتر، وانسخ على الكمبيوتر والصق على التليفون.
- **اقتران مرة واحدة**: بكود QR أو بكود من 6 أرقام، والتليفون بيفضل فاكر الكمبيوتر بعد كده.
- **إعدادات مفصّلة**: ارتفاع اللوحة، الثيم فاتح/غامق، لون اللوحة وشفافيتها، حجم الخط، انحناء الأزرار، سطر الأرقام، مدة الضغط المطول، سرعة مسح الحروف، المسافة التلقائية، الاقتراحات، الاهتزاز والصوت، مزامنة الحافظة، تصدير واستيراد الإعدادات، ومسح الكلمات المحفوظة.
- **محلي بالكامل**: مفيش سيرفر، مفيش سحابة، مفيش تسجيل دخول.

## المتطلبات

- تليفون أندرويد **7.0 (API 24)** أو أحدث.
- كمبيوتر **ويندوز 10 أو 11، 64-bit**.
- الجهازين على **نفس شبكة الواي فاي** (مش شبكة ضيوف).
- المنفذين دول لازم يكونوا مفتوحين على الكمبيوتر: **TCP 48222** للكتابة، و **UDP 48221** للبحث عن الكمبيوتر.

## التركيب (مرة واحدة)

**1) التطبيق على التليفون**

نزّل `PhoneKB-v6.1.apk` من صفحة [Releases](../../releases/latest) وثبّته. الأندرويد هيطلب منك تسمح بالتثبيت من مصدر غير معروف، لأن التطبيق مش على Google Play.

**2) برنامج الكمبيوتر**

نزّل `PhoneKB-receiver-6.0-win64.zip` من نفس الصفحة، وفك ضغطه في مجلد ثابت (مثلًا `C:\PhoneKB`، مش من داخل ملف الـ zip)، وشغّل `phonekb-receiver.exe`.

- **أول ما تشغّله ويندوز هيسأل عن الفايروول: علّم على Private networks واضغط Allow access.** لو السؤال مظهرش، افتح صفحة الحالة من أيقونة البرنامج في شريط المهام وشوف سطر Firewall.
- البرنامج بيقعد في شريط المهام جنب الساعة. من هناك: كود اقتران جديد، صفحة الحالة، إلغاء اقتران التليفونات، التشغيل مع ويندوز، إغلاق.

**3) الاقتران**

- هتفتح صفحة في المتصفح فيها QR code وكود من 6 أرقام.
- على التليفون: افتح تطبيق PhoneKB، اضغط **Scan QR**، وصوّر الكود (أو اكتب الـ 6 أرقام).
- فعّل الكيبورد: الإعدادات ← النظام ← اللغة والإدخال ← لوحات المفاتيح ← فعّل **PhoneKB**. بعدها اختاره من زر تبديل الكيبورد في أي مكان للكتابة.
- افتح Notepad على الكمبيوتر واضغط أي حرف على التليفون.

**التحقق من الملفات** (اختياري، بس بيضمن إن اللي نزّلته هو اللي اتبنى من الكود ده):

```
PhoneKB-v6.1.apk                  sha256 1e672cb9464a010d4f7a9e2a1c45d7649dea77ef8a3e988dc7c15db6e4542635
PhoneKB-receiver-6.0-win64.zip    sha256 5d6efd341e57108b3a3b6c41d3398264fd021a374e88b3f5b0a5542aab519e77
```

## إزاي تبني من المصدر

### تطبيق الأندرويد

محتاج: **JDK 17**، **Android SDK** (compileSdk 35)، **Gradle 8.7** (المشروع بيستخدم AGP 8.5.2).

```bash
cd android
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
gradle assembleRelease
```

الـ APK بيطلع في `app/build/outputs/apk/release/`.

التوقيع: سكربت البيلد بيقرأ `~/and/keys/keystore.properties` لو الملف موجود، ولو مش موجود البيلد بيكمل من غيره ويطلع APK من غير توقيع. **مفتاح التوقيع مش في الريبو** (وده مقصود)، فالبيلد عندك مش هيقدر يحدّث التطبيق اللي متثبت من الـ Release؛ هيتثبت جنبه كتطبيق جديد.

### برنامج الكمبيوتر

محتاج **Go 1.26** أو أحدث (`go.mod` بيعلن `go 1.26.0`).

```bash
cd receiver
GOOS=windows GOARCH=amd64 go build -ldflags "-s -w -H windowsgui" -o phonekb-receiver.exe .
```

نسخة لينكس (للتجربة والاختبارات، مش بتكتب على أي حاجة):

```bash
cd receiver
go build -o phonekb-receiver-linux .
./phonekb-receiver-linux -tcp 48222 -udp 48221 -state paired.json
```

### أدوات المطوّر في `dev/`

- `dev/tests/` — اختبارات الاتصال: بتشغّل كلاس الموبايل الحقيقي (`PhoneKbClient`) على الـ JVM ضد نسخة لينكس من برنامج الكمبيوتر، وبتغطي الاقتران، الإرسال، الحافظة في الاتجاهين، إعادة التشغيل، والإلغاء.
- `dev/harness/` — هارنس بيرسم شكل اللوحة من غير تليفون (Paparazzi) وبيطلع صور للمراجعة.

السكربتات دي فيها مسارات مطلقة من جهاز الكاتب، فهي نقطة بداية للمطوّر مش أمر جاهز تشغّله زي ما هو.

## اللي لسه ناقص

بصراحة، عشان تعرف إيه اللي بتاخده:

- **برنامج الكمبيوتر جديد ولسه بيتجرّب.** اتبنى واتجرب على ويندوز 10 وويندوز 11 (64-bit) بس. مش متجرب على ويندوز ARM، ولا ماك، ولا لينكس.
- **السرعة بتعتمد على الشبكة.** مفيش رقم مضمون لزمن الاستجابة؛ على واي فاي كويس الإحساس قريب من الكيبورد، وعلى شبكة ضعيفة هتحس بتأخير.
- **النوافذ المسؤولة (Run as administrator)**: ويندوز بيمنع أي برنامج عادي إنه يبعت ضغطات مفاتيح لنافذة مسؤولة. لو محتاج تكتب في نافذة زي دي، شغّل برنامج الكمبيوتر كمسؤول. ده حكم من ويندوز مش عيب في البرنامج.
- **شبكات الشركات والفنادق** اللي بتمنع الأجهزة تشوف بعض: البحث عن الكمبيوتر مش هيلاقيه. جرّب شبكة تانية أو هوت سبوت من التليفون.
- **مفيش تحديث تلقائي**: أي نسخة جديدة بتنزّلها بإيدك من صفحة Releases.
- **التخطيط العربي** فيه الحروف والحركات اللي على الضغط المطول، بس مش كيبورد عربي بكل خصائص الكيبوردات التجارية (مفيش تصحيح إملائي عربي مثلًا).

## الخصوصية

- مفيش إنترنت ومفيش سيرفر: النص بيمشي بين التليفون والكمبيوتر على الشبكة المحلية بس.
- الاقتران بيتم بكود مرة واحدة، والتليفون بيحتفظ بالتوكن. الكمبيوتر بيحتفظ بالـ hash بس (`%LOCALAPPDATA%\PhoneKB\paired.json`)، مش بالتوكن نفسه.
- مفيش تحليلات، مفيش إعلانات، مفيش جمع بيانات.
- الكلمات المحفوظة بتتخزن على التليفون، وتقدر تمسحها من الإعدادات.

## هيكل الريبو

```
android/     تطبيق الأندرويد (Java + Gradle) — v6.1
receiver/    برنامج الكمبيوتر (Go) — v6.0
dev/         أدوات المطوّر: اختبارات الاتصال وهارنس الرسم
docs/        صور التطبيق
```

## الترخيص

مفيش ملف رخصة في الريبو، والحقوق محفوظة لصاحب الريبو. الكود منشور هنا عشان تقراه وتتعلم منه. لو عايز تعيد استخدامه أو تعمل نسخة منه في مشروعك، كلّم صاحب الريبو الأول.

</div>

---

## English

**PhoneKB** is an Arabic-first Android keyboard (IME) that types on your Windows PC over the same Wi-Fi network. Whatever you type on the phone lands in the focused window on the computer, not in the phone.

`Android 7.0+ (API 24)` · `Windows 10/11 x64` · `Java` + `Go`

### What it does

- Full Arabic layout plus English, with one-tap (or long-press space) switching.
- Types into the PC, not the phone.
- A PC key strip above the keyboard: arrows, cut/copy/paste, undo/redo.
- Clipboard sharing both ways.
- Pair once with a QR code or a 6-digit code; the phone remembers the computer.
- Detailed settings: board height, light/dark theme, board colour and opacity, font size, key radius, number row, long-press delay, backspace speed, auto-space, suggestions, haptics, sounds, clipboard sync, settings export/import, saved-words management.
- Local network only: no server, no cloud, no account.

### Install

1. Download `PhoneKB-v6.1.apk` from [Releases](../../releases/latest) and install it (Android will ask you to allow installs from unknown sources).
2. Download `PhoneKB-receiver-6.0-win64.zip`, unzip it into a permanent folder such as `C:\PhoneKB`, and run `phonekb-receiver.exe`. Allow it on Private networks when Windows Firewall asks. It lives in the tray.
3. Open the status page the receiver serves, scan the QR code (or type the 6-digit code) in the PhoneKB app, then enable the keyboard in Android settings: System → Languages & input → On-screen keyboards → PhoneKB.

Ports used: **TCP 48222** for typing, **UDP 48221** for discovery.

### Build from source

Android (JDK 17, Android SDK with compileSdk 35, Gradle 8.7 / AGP 8.5.2):

```bash
cd android
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
gradle assembleRelease
```

The release signing key is deliberately not in this repository. Without it the build produces an unsigned APK that cannot update an already installed release build.

Windows receiver (Go 1.26+):

```bash
cd receiver
GOOS=windows GOARCH=amd64 go build -ldflags "-s -w -H windowsgui" -o phonekb-receiver.exe .
```

### Status and known limits

The PC side is new and still being tested. It has been built and tested on Windows 10 and Windows 11 (64-bit) only, not on Windows on ARM, macOS or Linux. Typing latency depends on the network; no fixed figure is promised. Windows blocks input into windows running as administrator unless the receiver also runs as administrator. Networks that isolate clients (guest Wi-Fi, many corporate networks) stop the discovery step, so the phone will not find the PC.

### Layout

```
android/     Android app (Java + Gradle), v6.1
receiver/    Windows receiver (Go), v6.0
dev/         connection tests and the layout render harness
docs/        app screenshots
```

### Licence

No licence file. All rights reserved by the repository owner. The code is public so it can be read and learned from; ask before reusing it in another project.
