# تطبيقات المسجل (CarUnit)

ثلاث تطبيقات خفيفة لمسجلات السيارات بنظام أندرويد (مبنيين لمسجل UIS7862 / TS10 بأندرويد 10). «الكاميرات» و«فحص المسجل» ما يطلبون صلاحية إنترنت، و«الواجهة» تستخدمه للطقس بس.

## واجهة المسجل (CarHome)
واجهة رئيسية داكنة جداً:
- ٢٤ شكل للساعة، واليوم، والتاريخ الميلادي والهجري (أم القرى)
- الأغنية الشغالة مع أزرار التحكم
- شريط جهة السواق: يوتيوب، يوتيوب ميوزك، قوقل ماب، كل التطبيقات، السطوع
- زر للكاميرا الخلفية بدون ريوس (وضغطة مطولة على الزر العائم تفتحها فوق أي تطبيق)، وتقفل لحالها إذا رجّعت ريوس أو بعد دقيقتين
- زر سطوع عائم فوق أي تطبيق، وتعتيم إضافي أخفت من أقل حد للجهاز، وليلي تلقائي مع الغروب، ويوقف التعتيم مع كاميرا الرجوع

التحميل: https://github.com/fawazqw/CarCheck/releases/latest/download/CarHome.apk

## فحص المسجل (CarCheck)
يفحص الجهاز ويقول لك وش يثقّله: صحة الجهاز، التطبيقات اللي تبدأ مع التشغيل أو تشتغل بالخلفية أو ما تستخدمها، الإعدادات اللي تأثر على السرعة، الانطفاء المفاجئ للمسجل وأنت تسوق (متى، والسرعة، والحرارة)، اختبار السلاسة وسرعة التخزين، وتقرير تقدر تشاركه.

التحميل: https://github.com/fawazqw/CarCheck/releases/latest/download/CarCheck.apk

## الكاميرات (CarCams)
تنبيه كاميرات السرعة والحزام والجوال والإشارات من ملف إكسل:
- استيراد المواقع من xlsx أو csv بأسماء الأعمدة (رقم الموقع، الإحداثية، النوع، سرعة الطريق، سرعة الرصد)، وشيت «المؤكدة» للمواقع المؤكدة
- فقاعة بعد تنازلي فوق قوقل ماب وأي تطبيق، بثلاث أشكال (حلقة، شريط، لوحة)، وتتجاهل كاميرات الاتجاه المعاكس
- يعرف السيارة على أي طريق بالضبط (يتابعها على خريطة الطرق)، فكاميرا الطريق الموازي ما تنبهك، ولو أخطأ: ضغطة طويلة على الفقاعة وما يعيدها
- إذا نظام المسجل ما أعطى الموقع، ياخذه من أسطر مستقبل GPS مباشرة
- إذا راح الموقع وأنت تسوق، صوت وإشعار صغير فوق أي تطبيق: «التنبيهات واقفة»، وثاني لما ترجع
- للتشخيص: يحفظ مسار دقيقة ونص وقت التنبيه الغلط أو إذا ضغطت «صار شي الحين»، وأسطر الطاقة وGPS والتوقفات من سجل النظام (إذا انعطى الأمر `pm grant com.carunit.cams android.permission.READ_LOGS`). كلها تبقى في المسجل، وما تطلع إلا في التقرير اللي تصدّره
- لوحة سرعة دائمة تعرف الطريق اللي أنت عليه من خريطة منطقة حائل (بدون نت) وتاخذ حده من ملف المواقع
- المواقع المحتملة والمؤكدة، وسؤال بعد المرور، وإعادة السؤال عن المؤكد بعد مدة تحددها
- خريطة داكنة، ووضع القيادة، ونسخة احتياطية

التحميل: https://github.com/fawazqw/CarCheck/releases/latest/download/CarCams.apk

---

Three small apps for Android car head units. GitHub Actions builds the APKs on every push and publishes them as a release. Builds are signed with one fixed key (in `signing/`) so each new version installs over the previous one. The launcher uses the Readex Pro font (SIL Open Font License), fetched at build time.

The cameras app bundles road data for the Hail region from OpenStreetMap (© OpenStreetMap contributors, ODbL) via Geofabrik's GCC extract. `.github/workflows/roads.yml` builds it (`tools/roads/build_roads.py`) and keeps it in the `roads` release, where the app build takes it from.

`shared/` holds what the apps have in common (the look, the diary, the report, crash keeping, sudden-restart log). `tools/enginetest/run.sh hail.bin` checks the alert engine off the device: its rules on a small made-up map, then hours of random drives on the real one. `tools/smoke/` drives the apps on an Android 10 emulator; a release is made only when both pass.
