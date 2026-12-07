# فحص المسجل (CarCheck)

تطبيق صغير لمسجلات السيارات بنظام أندرويد. يفحص الجهاز ويقول لك وش يثقّله:

- صحة الجهاز: الذاكرة، المساحة، الحرارة، تقييد المعالج، ومن متى آخر إعادة تشغيل
- التطبيقات: اللي تبدأ مع التشغيل، واللي تشتغل بالخلفية، واللي ما تستخدمها، وحجم كل تطبيق
- الإعدادات اللي تأثر على السرعة، مع زر يوديك لمكان كل إعداد
- اختبار السلاسة وسرعة التخزين، مع سجل للمقارنة قبل وبعد
- تقرير نصي تقدر تشاركه أو تحفظه

التطبيق ما يطلب صلاحية إنترنت، فما يرسل أي بيانات. يحتاج صلاحية وحدة بس: «الوصول لبيانات الاستخدام».

## التحميل
آخر نسخة جاهزة في صفحة Releases:
https://github.com/fawazqw/CarCheck/releases/latest/download/CarCheck.apk

GitHub Actions يبني الملف تلقائياً مع كل تحديث.

---

A small diagnostic app for Android car head units (built for a UIS7862 / TS10 unit on Android 10). It reports device health, startup and background apps, unused apps, speed-related settings, smoothness and storage tests, and a shareable text report. No internet permission; it only needs Usage access.
