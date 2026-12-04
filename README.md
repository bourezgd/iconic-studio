# iconic Studio (Android)

تطبيق داخلي لمنصة iconic: فيديو ← كادر + تحليل Gemini ← 5 عناوين للصورة المصغرة + 5 كابشن ← صورة مصغرة جاهزة.

## البناء
- ارفع المجلد إلى مستودع GitHub (فرع `main`) → يبني GitHub Actions ملف `iconic-studio.apk` تلقائياً ويضعه في Releases.
- أو افتح المشروع في Android Studio ثم Build ▸ Build APK.

## الملفات المهمة
- `assets/frame_full.png` الكادر + شعار iconic + ICONICTV.TV (مستخرج من min_reel.psd)
- `assets/frame_only.png` الكادر فقط
- `res/font/alhurra.ttf` للنص العربي، `res/font/nexa_heavy.ttf` للنص الفرنسي
- `ThumbnailComposer.kt` مقاسات وألوان القالب (من طبقات PSD)
- `Prompts.kt` تعليمات Gemini (أسلوب العناوين والكابشن)
