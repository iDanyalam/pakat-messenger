# افزودن ماژول جدید (شرط یا اقدام)

نیازی به تغییر موتور، UI یا دیتابیس نیست.

## شرط جدید
در `engine/.../Modules.kt` (یا هر فایل دیگر) یک `ConditionModule` بسازید و ثبت کنید:
```kotlin
registry.register(ConditionModule(
    type = "text.hasPhone",                // شناسه‌ی یکتا؛ در JSON استفاده می‌شود
    title = "متن شامل شماره‌ی موبایل",       // نام نمایشی فارسی
    category = "متن پیامک",                  // گروه در منوی انتخاب
    params = listOf(                         // فرم ویرایشگر خودکار از اینجا ساخته می‌شود
        ParamSpec("min", "حداقل تعداد", ParamKind.INT, default = 1),
    ),
) { p, ctx ->
    Regex("09[0-9]{9}").findAll(ctx.text).count() >= p.int("min", 1)
})
```
- `ctx.text` متن نرمال‌شده، `ctx.numbers`، `ctx.urls`، `ctx.sender`، `ctx.lists` در دسترس‌اند.
- برای کارآمدی، مقدارهای تکراری را در `EvalContext` به‌صورت `by lazy` اضافه کنید.
- ماژول‌های بیرونی: `RuleEngine(modules = ModuleRegistry.default().register(...))`؛ برای تغییر در برنامه، رجیستری `Graph.engine` در `Repository.kt` را اصلاح کنید.
- پارامترها: `TEXT`, `TEXT_LIST`, `INT`, `ENUM` (با `options`), `BOOL`.

## اقدام جدید
```kotlin
ActionRegistry.default().register(ActionModule("tag", "برچسب", listOf(ParamSpec("t","برچسب",ParamKind.TEXT))) { p, b, ctx ->
    b.logNotes += "tag=" + p.str("t")
})
```
برای اقدام‌هایی که اثر جدید روی پیامک دارند (مثلاً فوروارد)، فیلد جدید به `DecisionBuilder`/`Decision` اضافه کنید و در `MessageProcessor.process` اعمالش کنید.

## تست
در `engine/src/test/.../EngineTest.kt` تست بنویسید؛ اجرا: `./gradlew :engine:test`.
