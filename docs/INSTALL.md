<div dir="rtl">

# راهنمای نصب پاکت

## ۱. دانلود
از صفحه‌ی [Releases](../../../releases/latest) فایل `Pakat-Messenger-x.y.z.apk` را روی گوشی دانلود کنید.
(اختیاری) برای اطمینان از سالم بودن فایل، هش SHA-256 آن را با فایل `.sha256` همان نسخه مقایسه کنید.

## ۲. اگر Play Protect جلوی نصب را گرفت
گوگل نصب برنامه‌هایی را که مجوز پیامک دارند و از مرورگر یا پیام‌رسان دانلود شده‌اند، در بعضی کشورها خودکار مسدود می‌کند (پیام «App blocked to protect your device»). این ربطی به سالم نبودن برنامه ندارد؛ هر برنامه‌ی پیامکی خارج از فروشگاه همین وضع را دارد و درخواست بررسی برای «پاکت» به گوگل ارسال شده است.

راه‌ها، به ترتیب:
1. اگر پنجره گزینه‌ی **More details ← Install anyway** داشت، همان را بزنید.
2. **نصب با کامپیوتر (adb)** — این روش مسدود نمی‌شود:
   1. در گوشی: تنظیمات ← درباره‌ی گوشی ← اطلاعات نرم‌افزار ← هفت بار روی «شماره ساخت» بزنید تا گزینه‌های توسعه‌دهنده فعال شود.
   2. تنظیمات ← گزینه‌های توسعه‌دهنده ← **USB debugging** را روشن کنید.
   3. در کامپیوتر [Platform Tools](https://developer.android.com/tools/releases/platform-tools) را دانلود و از حالت فشرده خارج کنید.
   4. گوشی را با کابل وصل کنید، اجازه‌ی اشکال‌زدایی را روی گوشی تأیید کنید و در پوشه‌ی platform-tools بزنید:
      ```
      adb install Pakat-Messenger-x.y.z.apk
      ```
   5. برای به‌روزرسانی بعدی: `adb install -r Pakat-Messenger-x.y.z.apk`
3. منتظر نسخه‌ی فروشگاهی بمانید (در دست اقدام).

## ۳. اجازه‌ی «تنظیمات محدودشده» (اندروید ۱۳ به بعد)
اگر هنگام پیش‌فرض کردن پیام «App was denied access to be default SMS app» آمد یا مجوز پیامک خاکستری بود:
1. تنظیمات ← برنامه‌ها ← **پاکت**
2. منوی سه‌نقطه‌ی بالا ← **Allow restricted settings** (اجازه به تنظیمات محدودشده) و تأیید با اثر انگشت/رمز
3. به برنامه برگردید و دوباره «انتخاب به‌عنوان پیش‌فرض» را بزنید.

خود برنامه هم وقتی این خطا پیش بیاید همین راهنما را نشان می‌دهد و مستقیم به صفحه‌ی تنظیمات می‌برد.

## ۴. پیش‌فرض کردن و مجوزها
1. برنامه را باز کنید و «انتخاب به‌عنوان پیش‌فرض» را بزنید.
2. مجوزهای پیامک، مخاطبین و اعلان را بدهید. مجوز «تلفن» فقط در گوشی‌های دوسیمکارته و هنگام زدن «انتخاب سیم» خواسته می‌شود.
3. اگر مجوزی را قبلاً دستی گرفته‌اید، برنامه شما را به صفحه‌ی مجوزهای تنظیمات می‌برد.

## ۵. شروع کار
- **فیلترها** (منوی کناری): فیلترهای آماده فعال‌اند؛ می‌توانید ویرایش یا فیلتر تازه بسازید.
- **اسکن همه‌ی پیام‌ها** (بالای صفحه‌ی فیلترها): پیام‌های قبلی گوشی را دسته‌بندی می‌کند و تبلیغاتی‌ها را به قرنطینه می‌برد.
- **قرنطینه**: پیام‌های فیلترشده؛ «بازیابی» برمی‌گرداند، «حذف همه» یکجا پاک می‌کند.
- **فهرست‌ها**: فهرست سفید/سیاه، کلمات تبلیغاتی و گروه‌ها.
- برای دریافت MMS، اینترنت همراه (دیتا) باید روشن باشد.

## بازگشت به برنامه‌ی پیامک قبلی
تنظیمات ← برنامه‌ها ← برنامه‌های پیش‌فرض ← برنامه‌ی پیامک ← برنامه‌ی قبلی. پیام‌های صندوق گوشی دست‌نخورده می‌مانند؛ فقط پیام‌های قرنطینه داخل «پاکت» هستند، پس قبل از حذف برنامه آن‌ها را بازیابی کنید.

</div>

---

## Install guide (English)
1. Download `Pakat-Messenger-x.y.z.apk` from [Releases](../../../releases/latest).
2. If Google Play Protect shows **"App blocked to protect your device"** (it blocks every SMS app installed from a browser or messenger in some regions), install with a computer instead: enable *Developer options → USB debugging*, then run `adb install Pakat-Messenger-x.y.z.apk` with [Platform Tools](https://developer.android.com/tools/releases/platform-tools).
3. If setting it as the default SMS app fails with **"App was denied access to be default SMS app"**: *Settings → Apps → Pakat Messenger → ⋮ → Allow restricted settings*, then try again.
4. Open Pakat Messenger, tap **Set as default**, and grant SMS, Contacts and Notifications.
