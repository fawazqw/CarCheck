# تطبيقات المسجل (CarUnit)

ثلاث تطبيقات خفيفة لمسجلات السيارات بنظام أندرويد (مبنيين لمسجل UIS7862 / TS10 بأندرويد 10). ما يطلبون صلاحية إنترنت، فما يرسلون أي بيانات.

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

## الكاميرات (CarCams)
تنبيه كاميرات السرعة والحزام والجوال والإشارات من ملف إكسل:
- استيراد المواقع من xlsx أو csv بأسماء الأعمدة (رقم الموقع، الإحداثية، النوع، سرعة الطريق، سرعة الرصد)، وشيت «المؤكدة» للمواقع المؤكدة
- فقاعة بعد تنازلي فوق قوقل ماب وأي تطبيق، بثلاث أشكال (حلقة، شريط، لوحة)، وتتجاهل كاميرات الاتجاه المعاكس
- لوحة سرعة دائمة تعرف الطريق اللي أنت عليه من خريطة منطقة حائل (بدون نت) وتاخذ حده من ملف المواقع
- المواقع المحتملة والمؤكدة، وسؤال بعد المرور، وإعادة السؤال عن المؤكد بعد مدة تحددها
- خريطة داكنة، ووضع القيادة، ونسخة احتياطية

التحميل: https://github.com/fawazqw/CarCheck/releases/latest/download/CarCams.apk

---

Three small apps for Android car head units. GitHub Actions builds the APKs on every push and publishes them as a release. Builds are signed with one fixed key (in `signing/`) so each new version installs over the previous one. The launcher uses the Readex Pro font (SIL Open Font License), fetched at build time.

The cameras app bundles road data for the Hail region built at build time from OpenStreetMap (© OpenStreetMap contributors, ODbL) via Geofabrik's GCC extract (`tools/roads/build_roads.py`).
