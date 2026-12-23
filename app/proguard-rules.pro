# کد خود برنامه و موتور قوانین دست‌نخورده می‌ماند (فقط کتابخانه‌ها کوچک می‌شوند)،
# تا بازتاب/JSON و Room بدون ریسک کار کنند.
-keep class com.pakat.messenger.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
