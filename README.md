# تطبيقات المسجل (CarUnit)

تطبيقان خفيفان لمسجلات السيارات بنظام أندرويد (مبنيين لمسجل UIS7862 / TS10 بأندرويد 10). ما يطلبون صلاحية إنترنت، فما يرسلون أي بيانات.

## واجهة المسجل (CarHome)
واجهة رئيسية داكنة جداً:
- ساعة كبيرة، واليوم، والتاريخ الميلادي والهجري (أم القرى)
- الأغنية الشغالة مع أزرار التحكم
- شريط جهة السواق: يوتيوب، يوتيوب ميوزك، قوقل ماب، كل التطبيقات، السطوع
- زر سطوع عائم فوق أي تطبيق، وتعتيم إضافي أخفت من أقل حد للجهاز، وليلي تلقائي مع الغروب، ويوقف التعتيم مع كاميرا الرجوع

التحميل: https://github.com/fawazqw/CarCheck/releases/latest/download/CarHome.apk

## فحص المسجل (CarCheck)
يفحص الجهاز ويقول لك وش يثقّله: صحة الجهاز، التطبيقات اللي تبدأ مع التشغيل أو تشتغل بالخلفية أو ما تستخدمها، الإعدادات اللي تأثر على السرعة، اختبار السلاسة وسرعة التخزين، وتقرير تقدر تشاركه.

التحميل: https://github.com/fawazqw/CarCheck/releases/latest/download/CarCheck.apk

---

Two small apps for Android car head units. GitHub Actions builds both APKs on every push and publishes them as a release. Builds are signed with one fixed key (in `signing/`) so each new version installs over the previous one. The launcher uses the Readex Pro font (SIL Open Font License), fetched at build time.
