# راهنمای ساخت و ویرایش قوانین

## از داخل برنامه
تب **قوانین ← +**:
1. نام و اولویت (عدد کوچک‌تر زودتر اجرا می‌شود).
2. بخش **IF**: «+ شرط» ← نوع شرط ← مقدارها. با «+ گروه تو در تو» گروه بسازید و AND/OR/NOT را انتخاب کنید. هر شرط/گروه سوییچ فعال/غیرفعال دارد و هر شرط دکمه‌ی NOT.
3. **استثنا (UNLESS)** را روشن کنید تا شرایط ویژه‌ای قانون را لغو کند.
4. بخش **THEN**: یک یا چند اقدام.
5. «آزمایش قانون» پیش از ذخیره؛ سپس «ذخیره».
اگر «توقف پردازش» روشن باشد، قوانین بعدی بررسی نمی‌شوند.

## فرمت JSON
```json
{
  "schemaVersion": 1,
  "lists": { "whitelist": ["1000*"], "blacklist": [], "shorteners": ["bit.ly"], "promoWords": ["جایزه"],
             "senderGroups": { "بانک‌ها": ["1000*", "5000*"] } },
  "rules": [{
    "id": "my-rule", "name": "کد تأیید", "priority": 15, "stopProcessing": true, "enabled": true,
    "when": { "op": "AND", "children": [
        { "type": "num.digitsRange", "params": { "min": 4, "max": 6 } },
        { "type": "text.contains", "params": { "values": ["کد تأیید"], "mode": "any" } },
        { "type": "sender.inWhitelist" },
        { "op": "OR", "children": [ { "type": "url.any", "negate": true } ] } ] },
    "unless": { "op": "OR", "children": [ { "type": "url.shortened" } ] },
    "then": [ { "type": "allow" }, { "type": "category", "params": { "name": "احراز هویت" } } ]
  }]
}
```
هر گره می‌تواند `"enabled": false` داشته باشد؛ شرط می‌تواند `"negate": true` داشته باشد. نمونه‌ها: `samples/`.

## فهرست‌ها
- سفید/سیاه: شماره‌ی کامل، یا پیشوند با `*` (مثل `1000*`)، یا نام حرفی (مثل `BankMellat`). `+98912…` و `0912…` یکسان‌اند.
- کوتاه‌کننده‌ها، کلمات تبلیغاتی و گروه‌های فرستنده نیز در تنظیمات قابل ویرایش‌اند.

## مرجع شرط‌ها
**متن:** `text.contains` (یکی/همه/هیچ‌کدام؛ `*` مجاز) • `text.equals` • `text.startsWith` • `text.endsWith` • `text.wildcard` (`*`/`?` روی کل متن) • `text.length` • `text.script` (فارسی/انگلیسی/ترکیبی) • `text.special` (ایموجی/نویسه‌ی خاص) • `text.wordCount` • `text.regex` (چند الگو، any/all) • `text.near` • `text.repeated` • `text.promo`
**اعداد:** `num.exists` • `num.digitsExact` • `num.digitsRange` • `num.count` • `num.compare` (>, <, بازه) • `num.position` (ابتدا/انتها) • `num.pattern` (شروع/پایان با)
**لینک:** `url.any` • `url.scheme` • `url.shortened` • `url.domain` • `url.count` • `url.position` • `url.pattern`
**تاریخ/ساعت:** `date.jalali` • `date.gregorian` • `date.time` • `date.dateTime` • `date.format` • `date.bankPattern`
**فرستنده:** `sender.equals` • `sender.startsWith` • `sender.contains` • `sender.inWhitelist` • `sender.inBlacklist` • `sender.unknown` • `sender.service` • `sender.alpha` • `sender.group`

> وجود دامنه‌ی `.ir/.com/.net` به‌تنهایی هرگز نشانه‌ی تبلیغ نیست؛ فقط `url.shortened` یا ترکیب با سایر شرط‌ها تعیین‌کننده است. تشخیص عدد هم به‌تنهایی چیزی را مسدود/مجاز نمی‌کند.

## مرجع اقدام‌ها
`allow` • `spam` • `quarantine` • `delete` (`permanent`: حذف دائمی؛ پیش‌فرض خیر، در سطل ۳۰ روزه می‌ماند) • `silent` (بدون اعلان) • `mute` (اعلان بی‌صدا) • `category` • `markRead` • `log` • `notify` (اعلان سفارشی؛ متغیرها `{sender}` `{code}` `{body}`)
«حذف بدون اعلان» = `delete` + `silent`.

## تعارض قوانین
اولویت عددی تعیین می‌کند. اولین تصمیمِ قانون با اولویت بالاتر برنده است و در شبیه‌ساز «قانون تصمیم‌گیرنده» نشان داده می‌شود. برای محافظت مطلق، قانون «فرستندگان مورد اعتماد» (اولویت ۱۰ + توقف پردازش) را نگه دارید.
