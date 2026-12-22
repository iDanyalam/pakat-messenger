# ساخت APK قابل نصب با VS Code (ویندوز / مک / لینوکس)

> خروجی این مسیر: فایل `app-debug.apk` که روی هر گوشی اندروید ۱۲ به بالا نصب می‌شود.
> نیازی به نصب Android Studio نیست؛ فقط JDK و Android SDK command-line tools.

## ۱) پیش‌نیازها
1. **JDK 17** (مثلاً Temurin 17). بررسی: `java -version` باید 17 نشان دهد.
2. **VS Code** با افزونه‌های: *Kotlin* (fwcd)، *Gradle for Java* (Microsoft). (در پوشه‌ی `.vscode/extensions.json` پیشنهاد شده‌اند و VS Code خودش پیشنهاد نصب می‌دهد.)
3. **Android SDK**: یکی از دو راه
   - **راه الف (ساده‌تر):** Android Studio را فقط یک‌بار نصب کنید تا SDK دانلود شود (می‌توانید بعد از آن فقط از VS Code استفاده کنید).
   - **راه ب (بدون Android Studio):** «Command line tools» را از سایت developer.android.com/studio دانلود و در پوشه‌ی `~/Android/Sdk/cmdline-tools/latest` باز کنید.

## ۲) نصب اجزای SDK (یک‌بار)
در ترمینال (مسیر `sdkmanager` داخل cmdline-tools/latest/bin):
```
sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
```

## ۳) معرفی SDK به پروژه
در **ریشه‌ی پروژه** فایلی به نام `local.properties` بسازید:
```
sdk.dir=/مسیر/کامل/Android/Sdk
```
ویندوز: `sdk.dir=C\:\\Users\\NAME\\AppData\\Local\\Android\\Sdk`
(یا متغیر محیطی `ANDROID_HOME` را تنظیم کنید.)

## ۴) تست موتور و ساخت APK
پوشه‌ی پروژه را در VS Code باز کنید (File → Open Folder). سپس
`Terminal → Run Task…` و یکی از کارها را انتخاب کنید، یا دستی:
```
./gradlew :engine:test            # اجرای تست‌های واحد موتور
./gradlew :app:assembleDebug      # ساخت APK
```
(ویندوز: `gradlew.bat` به‌جای `./gradlew`)
بار اول چند دقیقه طول می‌کشد (دانلود Gradle و کتابخانه‌ها؛ اینترنت لازم است).

فایل خروجی:
```
app/build/outputs/apk/debug/app-debug.apk
```
این APK با کلید debug امضا می‌شود و مستقیم قابل نصب است.

## ۵) نصب روی گوشی
**روش USB:** در گوشی «Developer options → USB debugging» را روشن کنید، کابل بزنید و:
```
./gradlew :app:installDebug
```
یا `adb install -r app/build/outputs/apk/debug/app-debug.apk`

**روش انتقال فایل:** APK را به گوشی بفرستید و باز کنید.
نکات سامسونگ (One UI):
- **Auto Blocker** (تنظیمات ← امنیت و حریم خصوصی) نصب از منبع ناشناس را مسدود می‌کند؛ موقتاً خاموشش کنید.
- اجازه‌ی «Install unknown apps» را به برنامه‌ی فایل‌منیجر بدهید.
- اگر Play Protect هشدار داد، «Install anyway» را بزنید (برنامه‌ی خودتان است و امضای Google ندارد).

## ۶) راه‌اندازی در گوشی
1. برنامه را باز کنید و مجوزها را بدهید.
2. در داشبورد «انتخاب به‌عنوان پیش‌فرض» را بزنید و **فایروال پیامک** را به‌عنوان برنامه‌ی پیش‌فرض پیامک انتخاب کنید.
3. اگر مجوز SMS در پنجره‌ی مجوز ظاهر نشد (برای APKهای نصب‌شده از فایل): *تنظیمات ← برنامه‌ها ← فایروال پیامک ← ⋮ ← Allow restricted settings* و دوباره مجوزها را بدهید. نصب با `adb` معمولاً این مشکل را ندارد.
4. از تب «قوانین ← شبیه‌ساز» سناریوها را امتحان کنید، بعد پیامک واقعی بفرستید.

## ۷) نسخه‌ی Release با امضای خودتان (اختیاری)
```
keytool -genkey -v -keystore my-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias smsfw
```
فایل `keystore.properties` در ریشه‌ی پروژه (این فایل و `.jks` را هرگز در گیت نگذارید):
```
storeFile=my-release.jks
storePassword=****
keyAlias=smsfw
keyPassword=****
```
سپس `./gradlew :app:assembleRelease` ← خروجی: `app/build/outputs/apk/release/app-release.apk`

## ۸) رفع مشکلات رایج
| پیام | راه‌حل |
|---|---|
| `SDK location not found` | فایل `local.properties` یا `ANDROID_HOME` (مرحله ۳) |
| `Could not determine java version` / خطای JDK | JDK 17 نصب و `JAVA_HOME` را به آن اشاره دهید |
| `License for package ... not accepted` | `sdkmanager --licenses` |
| ارور کامپایل در Kotlin | متن خطا را برای توسعه‌دهنده بفرستید تا اصلاح شود |
| پیامک جدید در برنامه نمی‌آید | بررسی کنید برنامه پیش‌فرض SMS باشد |
