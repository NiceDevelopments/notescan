T.ru = {
  name: "Русский", dir: "ltr",
  title: "Политика конфиденциальности",
  updated: "Последнее обновление: 26 декабря 2026 г.",
  langLabel: "Язык",
  footer: "NoteScan — Политика конфиденциальности",
  binding: "Этот перевод предоставлен для удобства понимания. Юридическую силу имеет только немецкая версия.",
  facts: [
    ["Фото и ноты", "Приложение их не загружает на сервер"],
    ["Аккаунт / вход", "Не нужен"],
    ["Реклама / аналитика со стороны разработчика", "Нет"],
    ["Доступ в интернет", "Только для покупок в Google Play и диагностики ML Kit"]
  ],
  sections: [
    { h: "Коротко", p: [
      "NoteScan распознаёт фортепианные ноты с фотографий и проигрывает их. Распознавание, нотный набор и воспроизведение полностью происходят на твоём устройстве, а приложение <strong>само не отправляет никаких данных</strong>. Нет сервера разработчика, учётных записей, рекламы и аналитики со стороны разработчика. Разработчик не собирает персональные данные. Компоненты Google для распознавания текста и покупки отправляют в Google технические диагностические данные, см. ниже."
    ]},
    { h: "Камера, фото и файлы", p: [
      "Чтобы фотографировать ноты, приложение один раз запрашивает разрешение <em>Камера</em>. Камера работает, только пока открыт экран съёмки."
    ], ul: [
      "Фото из галереи выбираются через средство выбора фото Android. Приложение получает только выбранные снимки и не имеет доступа к остальной галерее.",
      "Файлы PDF и MusicXML открываются через диалог файлов Android. Приложение получает только выбранный файл.",
      "Фото, распознанные ноты, твои исправления и карандашные пометки хранятся только в собственном хранилище приложения на устройстве. При удалении пьесы они стираются; при удалении приложения стирается всё.",
      "<strong>Приложение ничего не загружает на сервер.</strong> Фото и ноты покидают твоё устройство, только если ты делишься ими, экспортируешь их или создаёшь их резервную копию либо если включено резервное копирование Android (см. ниже)."
    ]},
    { h: "Распознавание текста (Google ML Kit)", p: [
      "Для чтения названий, обозначений темпа, аппликатуры, обозначений аккордов и текстов песен приложение использует распознавание текста Google ML Kit. Модель встроена в приложение и работает на устройстве; изображения никуда не отправляются.",
      "По данным Google, ML Kit отправляет в Google в зашифрованном виде технические данные об использовании и производительности (тип устройства, версию приложения, скорость распознавания и случайный идентификатор установки, но не изображения и не распознанный текст) для диагностики и анализа использования. Разработчик этого приложения ничего из этого не получает. Подробнее: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>."
    ]},
    { h: "Какие данные хранятся на устройстве", p: [
      "Помимо твоих пьес, приложение сохраняет локально несколько настроек: светлая или тёмная тема, тактов в строке, показывать ли пометки и осветлённое фото, а также куплен ли NoteScan Pro.",
      "Это не персональные данные, и приложение никуда их не отправляет. Если включено резервное копирование Android, Android сохраняет данные приложений (в том числе, возможно, фото и пьесы) в твоём аккаунте Google; это функция системы, а не приложения."
    ]},
    { h: "Разовая покупка в Google Play", p: [
      "NoteScan бесплатен. Несколько страниц, PDF и инструменты для занятий открываются <strong>разовой покупкой в приложении</strong> («NoteScan Pro»). Покупку обрабатывает Google Play: приложение спрашивает у приложения Play Маркет на устройстве, есть ли покупка, — собственного сервера у него нет. Библиотека покупок Google (Google Play Billing Library) добавляет разрешения Android <em>Интернет</em> и <em>состояние сети</em>; через них Google может передавать себе технические диагностические данные о покупке. Разработчик этого приложения ничего из этого не получает.",
      "Платёжные данные обрабатывает исключительно Google; разработчик никогда не видит твоё имя, адрес или способ оплаты. Действует политика конфиденциальности Google: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>.", "Может появиться окно Google Play, где можно оценить приложение. Всё, что ты там вводишь, отправляется напрямую в Google Play."
    ]},
    { h: "Разрешения кратко", ul: [
      "<strong>Камера</strong> — только для съёмки нот, см. выше.",
      "<strong>Google Play Billing</strong> — для разовой покупки через Play Маркет.",
      "<strong>Интернет и состояние сети</strong> — приходят с библиотеками покупок и ML Kit от Google и используются для покупок и диагностических данных Google; само приложение через них данные не отправляет."
    ], p: [
      "Других разрешений приложение не запрашивает. Нет рекламы, аналитики со стороны разработчика и сервера разработчика. Какие технические данные отправляют компоненты Google, описано выше в разделах «Распознавание текста» и «Разовая покупка»."
    ]},
    { h: "Дети", p: [
      "Приложение предназначено для музыкантов любого возраста. Разработчик ни у кого не собирает данные — в том числе у детей."
    ]},
    { h: "Открытый исходный код", p: [
      "NoteScan — свободное ПО под лицензией AGPL-3.0. Исходный код открыт: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>."
    ]},
    { h: "Изменения этой политики", p: [
      "Если работа приложения изменится, эта страница будет обновлена, а дата выше — исправлена."
    ]},
    { h: "Ответственное лицо", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>Германия"
    ]},
    { h: "Контакты", p: [
      "С удовольствием ответим на вопросы о конфиденциальности: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.ar = {
  name: "العربية", dir: "rtl",
  title: "سياسة الخصوصية",
  updated: "آخر تحديث: 26 ديسمبر 2026",
  langLabel: "اللغة",
  footer: "NoteScan — سياسة الخصوصية",
  binding: "تُقدَّم هذه الترجمة لتسهيل الفهم. النسخة الألمانية وحدها هي الملزمة.",
  facts: [
    ["الصور والنوتات", "لا يرفعها التطبيق"],
    ["الحساب / تسجيل الدخول", "غير مطلوب"],
    ["الإعلانات / التحليلات من جانب المطوّر", "لا توجد"],
    ["الوصول إلى الإنترنت", "فقط لمشتريات Google Play وتشخيصات ML Kit"]
  ],
  sections: [
    { h: "باختصار", p: [
      "يقرأ NoteScan نوتات البيانو من الصور ويعزفها. يتم التعرّف والتنضيد والتشغيل بالكامل على جهازك، و<strong>لا يرسل التطبيق نفسه أي بيانات</strong>. لا يوجد خادم للمطوّر ولا حسابات مستخدمين ولا إعلانات ولا تحليلات من جانب المطوّر. لا يجمع المطوّر أي بيانات شخصية. ترسل مكوّنات Google الخاصة بالتعرّف على النص والشراء بيانات تشخيصية تقنية إلى Google، انظر أدناه."
    ]},
    { h: "الكاميرا والصور والملفات", p: [
      "لتصوير النوتات يطلب التطبيق مرة واحدة إذن <em>الكاميرا</em>. تعمل الكاميرا فقط ما دامت شاشة التصوير مفتوحة."
    ], ul: [
      "تختار الصور من المعرض بأداة اختيار الصور في Android. يتلقى التطبيق الصور التي تختارها فقط ولا يصل إلى بقية المعرض.",
      "تفتح ملفات PDF وMusicXML عبر نافذة الملفات في Android. يتلقى التطبيق الملف المختار فقط.",
      "تُحفظ الصور والنوتات المتعرَّف عليها وتصحيحاتك وملاحظات القلم الرصاص فقط في مساحة التخزين الخاصة بالتطبيق على جهازك. حذف مقطوعة يمحوها، وإلغاء تثبيت التطبيق يمحو كل شيء.",
      "<strong>لا يرفع التطبيق أي شيء.</strong> لا تغادر الصور والنوتات جهازك إلا إذا شاركتها أو صدّرتها أو نسختها احتياطيًا بنفسك، أو إذا كان النسخ الاحتياطي في Android مفعّلًا (انظر أدناه)."
    ]},
    { h: "التعرّف على النص (Google ML Kit)", p: [
      "لقراءة العناوين وإشارات السرعة وأرقام الأصابع ورموز التآلفات وكلمات الأغاني يستخدم التطبيق ميزة التعرّف على النص في Google ML Kit. النموذج مدمج في التطبيق ويعمل على جهازك، ولا تُرسل الصور إلى أي مكان.",
      "وفقًا لـ Google، يرسل ML Kit إلى Google بشكل مشفّر بيانات تقنية عن الاستخدام والأداء (نوع الجهاز وإصدار التطبيق وسرعة التعرّف ومعرّفًا عشوائيًا لكل عملية تثبيت، ولكن ليس الصور ولا النص المتعرَّف عليه) لأغراض التشخيص وتحليل الاستخدام. لا يتلقى مطوّر هذا التطبيق أيًّا منها. التفاصيل: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>."
    ]},
    { h: "البيانات المخزنة على الجهاز", p: [
      "إلى جانب مقطوعاتك، يحفظ التطبيق محليًّا بعض الإعدادات: المظهر الفاتح أو الداكن، وعدد المازورات في السطر، وإظهار الملاحظات والصورة المفتّحة أم لا، وما إذا تم شراء NoteScan Pro.",
      "هذه ليست بيانات شخصية ولا يرسلها التطبيق إلى أي مكان. إذا كان النسخ الاحتياطي في Android مفعّلًا، يحفظ Android بيانات التطبيقات (وقد تشمل الصور والمقطوعات) في حسابك على Google؛ هذه وظيفة في النظام وليست في التطبيق."
    ]},
    { h: "شراء لمرة واحدة عبر Google Play", p: [
      "NoteScan مجاني. يمكن فتح الصفحات المتعددة وملفات PDF وأدوات التمرين <strong>بعملية شراء واحدة داخل التطبيق</strong> («NoteScan Pro»). يتولى Google Play عملية الشراء: يسأل التطبيق تطبيق متجر Play على جهازك عمّا إذا كان الشراء موجودًا، وليس له خادم خاص. تضيف مكتبة الشراء من Google (Google Play Billing Library) إذنَي Android <em>الإنترنت</em> و<em>حالة الشبكة</em>؛ ومن خلالهما قد ترسل Google لنفسها بيانات تشخيص تقنية عن عملية الشراء. لا يتلقى مطوّر هذا التطبيق أيًّا منها.",
      "تعالج Google وحدها بيانات الدفع؛ ولا يرى المطوّر اسمك ولا عنوانك ولا وسيلة الدفع. تسري سياسة خصوصية Google: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>.", "قد تظهر نافذة من Google Play لتقييم التطبيق. ما تكتبه فيها يذهب مباشرةً إلى Google Play."
    ]},
    { h: "الأذونات بإيجاز", ul: [
      "<strong>الكاميرا</strong> — لتصوير النوتات فقط، انظر أعلاه.",
      "<strong>Google Play Billing</strong> — للشراء لمرة واحدة عبر تطبيق متجر Play.",
      "<strong>الإنترنت وحالة الشبكة</strong> — تأتي مع مكتبتي الشراء وML Kit من Google وتُستخدم للمشتريات وبيانات التشخيص لدى Google؛ ولا يرسل التطبيق نفسه أي بيانات عبرها."
    ], p: [
      "لا يطلب التطبيق أي أذونات أخرى. لا إعلانات ولا تحليلات من جانب المطوّر ولا خادم للمطوّر. البيانات التقنية التي ترسلها مكوّنات Google موضّحة أعلاه تحت «التعرّف على النص» و«شراء لمرة واحدة»."
    ]},
    { h: "الأطفال", p: [
      "التطبيق موجّه للموسيقيين من جميع الأعمار. لا يجمع المطوّر بيانات من أحد، بما في ذلك الأطفال."
    ]},
    { h: "مصدر مفتوح", p: [
      "NoteScan برنامج حر بموجب ترخيص AGPL-3.0. الشيفرة المصدرية متاحة للعموم: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>."
    ]},
    { h: "التغييرات على هذه السياسة", p: [
      "إذا تغيّرت طريقة عمل التطبيق، ستُحدَّث هذه الصفحة ويُعدَّل التاريخ أعلاه."
    ]},
    { h: "المسؤول عن البيانات", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>ألمانيا"
    ]},
    { h: "التواصل", p: [
      "يسعدنا الرد على أسئلة الخصوصية: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.hi = {
  name: "हिन्दी", dir: "ltr",
  title: "गोपनीयता नीति",
  updated: "अंतिम अपडेट: 26 दिसंबर 2026",
  langLabel: "भाषा",
  footer: "NoteScan — गोपनीयता नीति",
  binding: "यह अनुवाद समझने में आसानी के लिए दिया गया है। केवल जर्मन संस्करण ही बाध्यकारी है।",
  facts: [
    ["फ़ोटो और स्वरलिपि", "ऐप इन्हें अपलोड नहीं करता"],
    ["खाता / साइन-इन", "ज़रूरी नहीं"],
    ["विज्ञापन / डेवलपर द्वारा एनालिटिक्स", "कोई नहीं"],
    ["इंटरनेट एक्सेस", "केवल Google Play ख़रीद और ML Kit निदान के लिए"]
  ],
  sections: [
    { h: "संक्षेप में", p: [
      "NoteScan फ़ोटो से पियानो की स्वरलिपि पढ़ता है और उसे बजाता है। पहचान, स्वरलिपि बनाना और बजाना पूरी तरह आपके डिवाइस पर होता है, और ऐप <strong>ख़ुद कोई डेटा नहीं भेजता</strong>। डेवलपर का कोई सर्वर नहीं है, और कोई उपयोगकर्ता खाता, विज्ञापन या डेवलपर द्वारा एनालिटिक्स नहीं है। डेवलपर कोई व्यक्तिगत डेटा एकत्र नहीं करता। टेक्स्ट पहचान और ख़रीद के लिए Google के घटक Google को तकनीकी निदान डेटा भेजते हैं, नीचे देखें।"
    ]},
    { h: "कैमरा, फ़ोटो और फ़ाइलें", p: [
      "स्वरलिपि की फ़ोटो लेने के लिए ऐप एक बार <em>कैमरा</em> की अनुमति माँगता है। कैमरा केवल तब चलता है जब फ़ोटो स्क्रीन खुली हो।"
    ], ul: [
      "गैलरी से फ़ोटो आप Android फ़ोटो पिकर से चुनते हैं। ऐप को केवल आपकी चुनी हुई तस्वीरें मिलती हैं, बाक़ी गैलरी तक उसकी पहुँच नहीं होती।",
      "PDF और MusicXML फ़ाइलें आप Android फ़ाइल डायलॉग से खोलते हैं। ऐप को केवल चुनी हुई फ़ाइल मिलती है।",
      "फ़ोटो, पहचाने गए स्वर, आपके सुधार और पेंसिल नोट्स केवल आपके डिवाइस पर ऐप के अपने स्टोरेज में रहते हैं। पीस हटाने पर वे मिट जाते हैं; ऐप अनइंस्टॉल करने पर सब कुछ हट जाता है।",
      "<strong>ऐप कुछ भी अपलोड नहीं करता।</strong> फ़ोटो और स्वरलिपि आपके डिवाइस से तभी बाहर जाते हैं, जब आप ख़ुद उन्हें शेयर या एक्सपोर्ट करते हैं या उनका बैकअप लेते हैं, या जब Android बैकअप चालू हो (नीचे देखें)।"
    ]},
    { h: "टेक्स्ट पहचान (Google ML Kit)", p: [
      "शीर्षक, गति निर्देश, उँगली संख्याएँ, कॉर्ड चिह्न और गीत के बोल पढ़ने के लिए ऐप Google ML Kit की टेक्स्ट पहचान का उपयोग करता है। मॉडल ऐप में ही शामिल है और आपके डिवाइस पर चलता है; तस्वीरें कहीं नहीं भेजी जातीं।",
      "Google के अनुसार ML Kit निदान और उपयोग के विश्लेषण के लिए Google को एन्क्रिप्ट किया हुआ तकनीकी उपयोग और प्रदर्शन डेटा भेजता है (डिवाइस का प्रकार, ऐप का संस्करण, पहचान की गति और हर इंस्टॉलेशन के लिए एक रैंडम पहचानकर्ता, लेकिन तस्वीरें या पहचाना गया टेक्स्ट नहीं)। इस ऐप के डेवलपर को इसमें से कुछ नहीं मिलता। विवरण: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>।"
    ]},
    { h: "डिवाइस पर कौन-सा डेटा रहता है", p: [
      "आपके पीस के अलावा ऐप कुछ सेटिंग स्थानीय रूप से सहेजता है: लाइट या डार्क थीम, हर लाइन में बार, नोट्स और उजली फ़ोटो दिखाना या नहीं, और NoteScan Pro ख़रीदा गया है या नहीं।",
      "यह व्यक्तिगत डेटा नहीं है और ऐप इसे कहीं नहीं भेजता। अगर Android बैकअप चालू है, तो Android ऐप डेटा (जिसमें फ़ोटो और पीस भी हो सकती हैं) को आपके Google खाते में सहेजता है; यह ऑपरेटिंग सिस्टम का काम है, ऐप का नहीं।"
    ]},
    { h: "Google Play पर एक बार की ख़रीद", p: [
      "NoteScan मुफ़्त है। कई पेज, PDF और अभ्यास टूल <strong>ऐप में एक बार की ख़रीद</strong> (“NoteScan Pro”) से अनलॉक होते हैं। ख़रीद Google Play संभालता है: ऐप आपके डिवाइस के Play Store ऐप से पूछता है कि ख़रीद मौजूद है या नहीं — उसका अपना कोई सर्वर नहीं है। Google की ख़रीद लाइब्रेरी (Google Play Billing Library) अपने साथ Android अनुमतियाँ <em>इंटरनेट</em> और <em>नेटवर्क स्थिति</em> लाती है; इनके ज़रिए Google ख़रीद से जुड़ा तकनीकी निदान डेटा अपने पास भेज सकता है। इस ऐप के डेवलपर को इसमें से कुछ नहीं मिलता।",
      "भुगतान डेटा केवल Google संसाधित करता है; डेवलपर कभी आपका नाम, पता या भुगतान का तरीक़ा नहीं देखता। Google की गोपनीयता नीति लागू होती है: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>।", "ऐप को रेटिंग देने के लिए Google Play की एक विंडो दिख सकती है। वहाँ आप जो लिखते हैं, वह सीधे Google Play को जाता है।"
    ]},
    { h: "अनुमतियाँ एक नज़र में", ul: [
      "<strong>कैमरा</strong> — केवल स्वरलिपि की फ़ोटो लेने के लिए, ऊपर देखें।",
      "<strong>Google Play Billing</strong> — Play Store ऐप के ज़रिए एक बार की ख़रीद के लिए।",
      "<strong>इंटरनेट और नेटवर्क स्थिति</strong> — Google की ख़रीद और ML Kit लाइब्रेरी के साथ आती हैं और ख़रीद तथा Google के निदान डेटा के लिए उपयोग होती हैं; ऐप ख़ुद इनसे कोई डेटा नहीं भेजता।"
    ], p: [
      "ऐप कोई अन्य अनुमति नहीं माँगता। कोई विज्ञापन, डेवलपर द्वारा एनालिटिक्स या डेवलपर सर्वर नहीं। Google के घटक कौन-सा तकनीकी डेटा भेजते हैं, यह ऊपर “टेक्स्ट पहचान” और “एक बार की ख़रीद” में बताया गया है।"
    ]},
    { h: "बच्चे", p: [
      "ऐप हर उम्र के संगीतकारों के लिए है। डेवलपर किसी से भी डेटा एकत्र नहीं करता — बच्चों से भी नहीं।"
    ]},
    { h: "ओपन सोर्स", p: [
      "NoteScan AGPL-3.0 के तहत मुफ़्त सॉफ़्टवेयर है। सोर्स कोड सार्वजनिक है: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>।"
    ]},
    { h: "इस नीति में बदलाव", p: [
      "अगर ऐप के काम करने का तरीक़ा बदलता है, तो यह पेज अपडेट किया जाएगा और ऊपर की तारीख़ बदली जाएगी।"
    ]},
    { h: "डेटा नियंत्रक", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>जर्मनी"
    ]},
    { h: "संपर्क", p: [
      "गोपनीयता से जुड़े सवालों का हम ख़ुशी से जवाब देंगे: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.th = {
  name: "ไทย", dir: "ltr",
  title: "นโยบายความเป็นส่วนตัว",
  updated: "อัปเดตล่าสุด: 26 ธันวาคม 2026",
  langLabel: "ภาษา",
  footer: "NoteScan — นโยบายความเป็นส่วนตัว",
  binding: "คำแปลนี้จัดทำขึ้นเพื่อให้เข้าใจง่าย ฉบับภาษาเยอรมันเท่านั้นที่มีผลผูกพัน",
  facts: [
    ["รูปภาพและโน้ต", "แอปไม่อัปโหลด"],
    ["บัญชี / การลงชื่อเข้าใช้", "ไม่จำเป็น"],
    ["โฆษณา / การวิเคราะห์โดยผู้พัฒนา", "ไม่มี"],
    ["การเข้าถึงอินเทอร์เน็ต", "เฉพาะการซื้อใน Google Play และการวินิจฉัยของ ML Kit"]
  ],
  sections: [
    { h: "โดยสรุป", p: [
      "NoteScan อ่านโน้ตเปียโนจากรูปภาพและเล่นให้ฟัง การจดจำ การจัดโน้ต และการเล่นทั้งหมดเกิดขึ้นบนอุปกรณ์ของคุณ และแอป<strong>ไม่ส่งข้อมูลใดๆ ออกไปเอง</strong> ไม่มีเซิร์ฟเวอร์ของผู้พัฒนา ไม่มีบัญชีผู้ใช้ ไม่มีโฆษณา และไม่มีการวิเคราะห์โดยผู้พัฒนา ผู้พัฒนาไม่เก็บข้อมูลส่วนบุคคลใดๆ ส่วนประกอบของ Google สำหรับการจดจำข้อความและการซื้อจะส่งข้อมูลการวินิจฉัยทางเทคนิคไปยัง Google ดูด้านล่าง"
    ]},
    { h: "กล้อง รูปภาพ และไฟล์", p: [
      "เพื่อถ่ายภาพโน้ต แอปจะขอสิทธิ์<em>กล้อง</em>เพียงครั้งเดียว กล้องทำงานเฉพาะขณะที่หน้าจอถ่ายภาพเปิดอยู่"
    ], ul: [
      "คุณเลือกรูปจากแกลเลอรีด้วยตัวเลือกรูปภาพของ Android แอปจะได้รับเฉพาะรูปที่คุณเลือกและไม่สามารถเข้าถึงส่วนอื่นของแกลเลอรี",
      "คุณเปิดไฟล์ PDF และ MusicXML ผ่านหน้าต่างไฟล์ของ Android แอปจะได้รับเฉพาะไฟล์ที่เลือก",
      "รูปภาพ โน้ตที่จดจำได้ การแก้ไข และบันทึกด้วยดินสอจะเก็บไว้ในพื้นที่จัดเก็บของแอปบนอุปกรณ์ของคุณเท่านั้น การลบเพลงจะลบข้อมูลเหล่านั้น และการถอนการติดตั้งแอปจะลบทุกอย่าง",
      "<strong>แอปไม่อัปโหลดสิ่งใด</strong> รูปภาพและโน้ตจะออกจากอุปกรณ์ของคุณก็ต่อเมื่อคุณแชร์ ส่งออก หรือสำรองข้อมูลด้วยตนเอง หรือเมื่อเปิดการสำรองข้อมูลของ Android ไว้ (ดูด้านล่าง)"
    ]},
    { h: "การจดจำข้อความ (Google ML Kit)", p: [
      "เพื่ออ่านชื่อเพลง เครื่องหมายความเร็ว เลขนิ้ว สัญลักษณ์คอร์ด และเนื้อเพลง แอปใช้การจดจำข้อความของ Google ML Kit โมเดลอยู่ในแอปและทำงานบนอุปกรณ์ของคุณ รูปภาพไม่ถูกส่งไปที่ใด",
      "ตามข้อมูลของ Google, ML Kit จะส่งข้อมูลทางเทคนิคเกี่ยวกับการใช้งานและประสิทธิภาพ (ประเภทอุปกรณ์ เวอร์ชันแอป ความเร็วในการจดจำ และรหัสสุ่มประจำการติดตั้งแต่ละครั้ง แต่ไม่รวมรูปภาพหรือข้อความที่จดจำได้) ไปยัง Google แบบเข้ารหัส เพื่อการวินิจฉัยและการวิเคราะห์การใช้งาน ผู้พัฒนาแอปนี้ไม่ได้รับข้อมูลเหล่านี้ รายละเอียด: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>"
    ]},
    { h: "ข้อมูลที่เก็บบนอุปกรณ์", p: [
      "นอกจากเพลงของคุณ แอปจะบันทึกการตั้งค่าบางอย่างไว้ในเครื่อง ได้แก่ ธีมสว่างหรือมืด จำนวนห้องต่อบรรทัด การแสดงบันทึกและรูปที่ปรับให้สว่าง และสถานะการซื้อ NoteScan Pro",
      "สิ่งเหล่านี้ไม่ใช่ข้อมูลส่วนบุคคล และแอปไม่ส่งไปที่ใด หากเปิดการสำรองข้อมูลของ Android ไว้ Android จะบันทึกข้อมูลแอป (ซึ่งอาจรวมถึงรูปภาพและเพลง) ลงในบัญชี Google ของคุณ ซึ่งเป็นฟังก์ชันของระบบปฏิบัติการ ไม่ใช่ของแอป"
    ]},
    { h: "การซื้อครั้งเดียวผ่าน Google Play", p: [
      "NoteScan ใช้ฟรี หลายหน้า PDF และเครื่องมือฝึกซ้อมปลดล็อกได้ด้วย<strong>การซื้อในแอปครั้งเดียว</strong> (“NoteScan Pro”) Google Play เป็นผู้ดำเนินการซื้อ: แอปจะถามแอป Play Store บนอุปกรณ์ของคุณว่ามีการซื้อหรือไม่ โดยแอปไม่มีเซิร์ฟเวอร์ของตัวเอง ไลบรารีการซื้อของ Google (Google Play Billing Library) มาพร้อมสิทธิ์ Android <em>อินเทอร์เน็ต</em>และ<em>สถานะเครือข่าย</em> ซึ่ง Google อาจใช้ส่งข้อมูลการวินิจฉัยทางเทคนิคเกี่ยวกับการซื้อไปยังตนเอง ผู้พัฒนาแอปนี้ไม่ได้รับข้อมูลเหล่านี้",
      "ข้อมูลการชำระเงินประมวลผลโดย Google เท่านั้น ผู้พัฒนาจะไม่เห็นชื่อ ที่อยู่ หรือวิธีชำระเงินของคุณ นโยบายความเป็นส่วนตัวของ Google มีผลบังคับใช้: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>", "อาจมีหน้าต่างของ Google Play ปรากฏขึ้นเพื่อให้คุณให้คะแนนแอป สิ่งที่คุณกรอกในนั้นจะส่งไปยัง Google Play โดยตรง"
    ]},
    { h: "สิทธิ์โดยสรุป", ul: [
      "<strong>กล้อง</strong> — สำหรับถ่ายภาพโน้ตเท่านั้น ดูด้านบน",
      "<strong>Google Play Billing</strong> — สำหรับการซื้อครั้งเดียวผ่านแอป Play Store",
      "<strong>อินเทอร์เน็ตและสถานะเครือข่าย</strong> — มาพร้อมไลบรารีการซื้อและ ML Kit ของ Google และใช้สำหรับการซื้อและข้อมูลการวินิจฉัยของ Google แอปเองไม่ได้ส่งข้อมูลผ่านช่องทางนี้"
    ], p: [
      "แอปไม่ขอสิทธิ์อื่นใด ไม่มีโฆษณา ไม่มีการวิเคราะห์โดยผู้พัฒนา และไม่มีเซิร์ฟเวอร์ของผู้พัฒนา ข้อมูลทางเทคนิคที่ส่วนประกอบของ Google ส่งมีอธิบายไว้ด้านบนในหัวข้อ “การจดจำข้อความ” และ “การซื้อครั้งเดียว”"
    ]},
    { h: "เด็ก", p: [
      "แอปนี้สำหรับนักดนตรีทุกวัย ผู้พัฒนาไม่เก็บข้อมูลจากผู้ใดเลย รวมถึงเด็ก"
    ]},
    { h: "โอเพนซอร์ส", p: [
      "NoteScan เป็นซอฟต์แวร์เสรีภายใต้สัญญาอนุญาต AGPL-3.0 ซอร์สโค้ดเปิดเผยต่อสาธารณะ: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>"
    ]},
    { h: "การเปลี่ยนแปลงนโยบายนี้", p: [
      "หากการทำงานของแอปเปลี่ยนไป หน้านี้จะได้รับการอัปเดตและวันที่ด้านบนจะถูกปรับ"
    ]},
    { h: "ผู้ควบคุมข้อมูล", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>เยอรมนี"
    ]},
    { h: "ติดต่อ", p: [
      "ยินดีตอบคำถามเกี่ยวกับความเป็นส่วนตัว: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.id = {
  name: "Bahasa Indonesia", dir: "ltr",
  title: "Kebijakan Privasi",
  updated: "Terakhir diperbarui: 26 Desember 2026",
  langLabel: "Bahasa",
  footer: "NoteScan — Kebijakan Privasi",
  binding: "Terjemahan ini disediakan untuk memudahkan pemahaman. Hanya versi bahasa Jerman yang mengikat.",
  facts: [
    ["Foto dan partitur", "Tidak diunggah oleh aplikasi"],
    ["Akun / masuk", "Tidak diperlukan"],
    ["Iklan / analitik oleh pengembang", "Tidak ada"],
    ["Akses internet", "Hanya untuk pembelian Google Play dan diagnostik ML Kit"]
  ],
  sections: [
    { h: "Singkatnya", p: [
      "NoteScan membaca partitur piano dari foto dan memainkannya. Pengenalan, penataan not, dan pemutaran sepenuhnya berlangsung di perangkatmu, dan aplikasi <strong>tidak mengirim data sendiri</strong>. Tidak ada server pengembang, akun pengguna, iklan, atau analitik oleh pengembang. Pengembang tidak mengumpulkan data pribadi. Komponen Google untuk pengenalan teks dan pembelian mengirim data diagnostik teknis ke Google, lihat di bawah."
    ]},
    { h: "Kamera, foto, dan file", p: [
      "Untuk memotret partitur, aplikasi meminta izin <em>Kamera</em> satu kali. Kamera hanya aktif selama layar foto terbuka."
    ], ul: [
      "Foto dari galeri dipilih dengan pemilih foto Android. Aplikasi hanya menerima gambar yang kamu pilih dan tidak dapat mengakses bagian galeri lainnya.",
      "File PDF dan MusicXML dibuka melalui dialog file Android. Aplikasi hanya menerima file yang dipilih.",
      "Foto, not yang dikenali, koreksimu, dan catatan pensil hanya disimpan di penyimpanan milik aplikasi di perangkatmu. Menghapus lagu akan menghapusnya; mencopot aplikasi menghapus semuanya.",
      "<strong>Aplikasi tidak mengunggah apa pun.</strong> Foto dan partitur hanya meninggalkan perangkatmu jika kamu sendiri membagikan, mengekspor, atau mencadangkannya, atau jika pencadangan Android aktif (lihat di bawah)."
    ]},
    { h: "Pengenalan teks (Google ML Kit)", p: [
      "Untuk membaca judul, tanda tempo, penjarian, simbol akor, dan lirik, aplikasi menggunakan pengenalan teks Google ML Kit. Modelnya tertanam di aplikasi dan berjalan di perangkatmu; gambar tidak dikirim ke mana pun.",
      "Menurut Google, ML Kit mengirim data teknis penggunaan dan kinerja (jenis perangkat, versi aplikasi, kecepatan pengenalan, dan pengenal acak per instalasi, tetapi bukan gambar atau teks yang dikenali) secara terenkripsi ke Google untuk diagnostik dan analisis penggunaan. Pengembang aplikasi ini tidak menerima apa pun darinya. Detail: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>."
    ]},
    { h: "Data yang tersimpan di perangkat", p: [
      "Selain lagu-lagumu, aplikasi menyimpan beberapa setelan secara lokal: tema terang atau gelap, birama per baris, apakah catatan dan foto yang dicerahkan ditampilkan, dan apakah NoteScan Pro sudah dibeli.",
      "Ini bukan data pribadi dan aplikasi tidak mengirimkannya ke mana pun. Jika pencadangan Android aktif, Android menyimpan data aplikasi (yang dapat mencakup foto dan lagu) ke akun Google-mu; itu fungsi sistem operasi, bukan aplikasi."
    ]},
    { h: "Pembelian satu kali di Google Play", p: [
      "NoteScan gratis. Beberapa halaman, PDF, dan alat latihan dibuka dengan <strong>pembelian dalam aplikasi satu kali</strong> (“NoteScan Pro”). Google Play menangani pembelian: aplikasi menanyakan ke aplikasi Play Store di perangkatmu apakah pembelian ada — aplikasi tidak memiliki server sendiri. Pustaka pembelian Google (Google Play Billing Library) membawa izin Android <em>Internet</em> dan <em>status jaringan</em>; melaluinya Google dapat mengirim data diagnostik teknis tentang pembelian ke dirinya sendiri. Pengembang aplikasi ini tidak menerima apa pun darinya.",
      "Data pembayaran hanya diproses oleh Google; pengembang tidak pernah melihat nama, alamat, atau metode pembayaranmu. Berlaku kebijakan privasi Google: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>.", "Jendela Google Play dapat muncul agar kamu bisa menilai aplikasi. Apa yang kamu isi di sana langsung dikirim ke Google Play."
    ]},
    { h: "Ringkasan izin", ul: [
      "<strong>Kamera</strong> — hanya untuk memotret partitur, lihat di atas.",
      "<strong>Google Play Billing</strong> — untuk pembelian satu kali melalui aplikasi Play Store.",
      "<strong>Internet dan status jaringan</strong> — dibawa oleh pustaka pembelian dan ML Kit dari Google dan dipakai untuk pembelian serta data diagnostik Google; aplikasi sendiri tidak mengirim data melaluinya."
    ], p: [
      "Aplikasi tidak meminta izin lain. Tidak ada iklan, analitik oleh pengembang, atau server pengembang. Data teknis yang dikirim komponen Google dijelaskan di atas pada bagian “Pengenalan teks” dan “Pembelian satu kali”."
    ]},
    { h: "Anak-anak", p: [
      "Aplikasi ditujukan untuk musisi segala usia. Pengembang tidak mengumpulkan data dari siapa pun — termasuk anak-anak."
    ]},
    { h: "Sumber terbuka", p: [
      "NoteScan adalah perangkat lunak bebas di bawah AGPL-3.0. Kode sumbernya publik: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>."
    ]},
    { h: "Perubahan kebijakan ini", p: [
      "Jika cara kerja aplikasi berubah, halaman ini akan diperbarui dan tanggal di atas disesuaikan."
    ]},
    { h: "Pengendali data", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>Jerman"
    ]},
    { h: "Kontak", p: [
      "Dengan senang hati kami menjawab pertanyaan tentang privasi: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.ja = {
  name: "日本語", dir: "ltr",
  title: "プライバシーポリシー",
  updated: "最終更新日：2026年12月26日",
  langLabel: "言語",
  footer: "NoteScan — プライバシーポリシー",
  binding: "この翻訳は理解の助けとして提供されています。法的拘束力を持つのはドイツ語版のみです。",
  facts: [
    ["写真と楽譜", "アプリはアップロードしません"],
    ["アカウント / ログイン", "不要"],
    ["広告 / 開発者による分析", "なし"],
    ["インターネット接続", "Google Play の購入と ML Kit の診断のみ"]
  ],
  sections: [
    { h: "概要", p: [
      "NoteScan は写真からピアノの楽譜を読み取り、演奏します。認識・浄書・再生はすべて端末内で行われ、アプリ自体は<strong>データを送信しません</strong>。開発者のサーバー、ユーザーアカウント、広告、開発者による分析はありません。開発者は個人データを収集しません。Google のテキスト認識と購入処理のコンポーネントは、技術的な診断データを Google に送信します（下記参照）。"
    ]},
    { h: "カメラ、写真、ファイル", p: [
      "楽譜を撮影するため、アプリは一度だけ<em>カメラ</em>の権限を求めます。カメラは撮影画面が開いている間だけ動作します。"
    ], ul: [
      "ギャラリーの写真は Android のフォトピッカーで選びます。アプリが受け取るのは選んだ画像だけで、ギャラリーのほかの部分にはアクセスできません。",
      "PDF と MusicXML ファイルは Android のファイルダイアログで開きます。アプリが受け取るのは選んだファイルだけです。",
      "写真、認識した音符、修正内容、鉛筆の書き込みは端末内のアプリ専用ストレージにのみ保存されます。曲を削除すると消え、アプリをアンインストールするとすべて削除されます。",
      "<strong>アプリは何もアップロードしません。</strong>写真や楽譜が端末の外に出るのは、自分で共有・書き出し・バックアップをした場合、または Android のバックアップが有効な場合だけです（下記参照）。"
    ]},
    { h: "テキスト認識（Google ML Kit）", p: [
      "タイトル、テンポ表示、運指、コードネーム、歌詞を読み取るため、アプリは Google ML Kit のテキスト認識を使います。モデルはアプリに組み込まれていて端末内で動作し、画像はどこにも送信されません。",
      "Google によると、ML Kit は診断と利用状況の分析のため、技術的な利用状況とパフォーマンスのデータ（端末の種類、アプリのバージョン、認識の速さ、インストールごとのランダムな識別子。画像や認識したテキストは含みません）を暗号化して Google に送信します。このアプリの開発者はそれを一切受け取りません。詳細：<a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>"
    ]},
    { h: "端末に保存されるデータ", p: [
      "曲のほかに、アプリはいくつかの設定を端末に保存します：ライト／ダークテーマ、1段あたりの小節数、書き込みと明るくした写真を表示するかどうか、NoteScan Pro を購入済みかどうか。",
      "これらは個人データではなく、アプリがどこかに送信することもありません。Android のバックアップが有効な場合、Android はアプリデータ（写真や曲が含まれることがあります）を Google アカウントに保存しますが、これは OS の機能であり、アプリの機能ではありません。"
    ]},
    { h: "Google Play での買い切り購入", p: [
      "NoteScan は無料です。複数ページ、PDF、練習ツールは<strong>1回限りのアプリ内購入</strong>（「NoteScan Pro」）で利用できるようになります。購入は Google Play が処理します。アプリは端末の Play ストアアプリに購入の有無を問い合わせるだけで、独自のサーバーはありません。Google の購入ライブラリ（Google Play Billing Library）には Android の権限<em>インターネット</em>と<em>ネットワーク状態</em>が含まれており、Google はこれを通じて購入に関する技術的な診断データを自社に送信することがあります。このアプリの開発者はそれを一切受け取りません。",
      "支払いデータは Google だけが処理し、開発者があなたの名前、住所、支払い方法を見ることはありません。Google のプライバシーポリシーが適用されます：<a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>", "アプリを評価するための Google Play のウィンドウが表示されることがあります。そこに入力した内容は Google Play に直接送信されます。"
    ]},
    { h: "権限の一覧", ul: [
      "<strong>カメラ</strong> — 楽譜の撮影のみ（上記参照）。",
      "<strong>Google Play Billing</strong> — Play ストアアプリを通じた買い切り購入のため。",
      "<strong>インターネットとネットワーク状態</strong> — Google の購入ライブラリと ML Kit に含まれ、購入と Google の診断データに使われます。アプリ自体がこれを通じてデータを送ることはありません。"
    ], p: [
      "アプリはこれ以外の権限を求めません。広告、開発者による分析、開発者のサーバーはありません。Google のコンポーネントが送信する技術データについては、上記の「テキスト認識」と「買い切り購入」に記載しています。"
    ]},
    { h: "お子様について", p: [
      "このアプリはあらゆる年齢の音楽家向けです。開発者は、お子様を含め誰からもデータを収集しません。"
    ]},
    { h: "オープンソース", p: [
      "NoteScan は AGPL-3.0 ライセンスのフリーソフトウェアです。ソースコードは公開されています：<a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>"
    ]},
    { h: "このポリシーの変更", p: [
      "アプリの仕組みが変わった場合、このページを更新し、上の日付を変更します。"
    ]},
    { h: "データ管理者", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>ドイツ"
    ]},
    { h: "お問い合わせ", p: [
      "プライバシーに関するご質問にお答えします：<a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.ko = {
  name: "한국어", dir: "ltr",
  title: "개인정보 처리방침",
  updated: "최종 업데이트: 2026년 12월 26일",
  langLabel: "언어",
  footer: "NoteScan — 개인정보 처리방침",
  binding: "이 번역은 이해를 돕기 위해 제공됩니다. 법적 효력은 독일어판에만 있습니다.",
  facts: [
    ["사진과 악보", "앱이 업로드하지 않음"],
    ["계정 / 로그인", "필요 없음"],
    ["광고 / 개발자에 의한 분석", "없음"],
    ["인터넷 접근", "Google Play 구매와 ML Kit 진단에만 사용"]
  ],
  sections: [
    { h: "요약", p: [
      "NoteScan은 사진에서 피아노 악보를 읽고 연주합니다. 인식, 악보 조판, 재생은 모두 기기 안에서 이루어지며, 앱은 <strong>스스로 어떤 데이터도 보내지 않습니다</strong>. 개발자 서버, 사용자 계정, 광고, 개발자에 의한 분석이 없습니다. 개발자는 개인정보를 수집하지 않습니다. Google의 텍스트 인식 및 구매 구성 요소는 기술적인 진단 데이터를 Google에 보냅니다. 아래를 참고하세요."
    ]},
    { h: "카메라, 사진, 파일", p: [
      "악보를 촬영하기 위해 앱은 <em>카메라</em> 권한을 한 번 요청합니다. 카메라는 촬영 화면이 열려 있을 때만 작동합니다."
    ], ul: [
      "갤러리의 사진은 Android 사진 선택 도구로 고릅니다. 앱은 선택한 이미지만 받으며 나머지 갤러리에는 접근할 수 없습니다.",
      "PDF와 MusicXML 파일은 Android 파일 대화상자로 엽니다. 앱은 선택한 파일만 받습니다.",
      "사진, 인식된 음표, 수정 내용, 연필 메모는 기기의 앱 전용 저장공간에만 저장됩니다. 곡을 삭제하면 지워지고, 앱을 삭제하면 모두 지워집니다.",
      "<strong>앱은 아무것도 업로드하지 않습니다.</strong> 사진과 악보는 직접 공유하거나 내보내거나 백업할 때, 또는 Android 백업이 켜져 있을 때만 기기 밖으로 나갑니다(아래 참고)."
    ]},
    { h: "텍스트 인식 (Google ML Kit)", p: [
      "제목, 템포 표시, 운지, 코드 기호, 가사를 읽기 위해 앱은 Google ML Kit 텍스트 인식을 사용합니다. 모델은 앱에 포함되어 기기에서 실행되며, 이미지는 어디로도 전송되지 않습니다.",
      "Google에 따르면 ML Kit는 진단과 사용 분석을 위해 기술적인 사용 및 성능 데이터(기기 종류, 앱 버전, 인식 속도, 설치별 임의 식별자. 단, 이미지나 인식된 텍스트는 제외)를 암호화하여 Google에 보냅니다. 이 앱의 개발자는 이를 전혀 받지 않습니다. 자세히 보기: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>"
    ]},
    { h: "기기에 저장되는 데이터", p: [
      "곡 외에 앱은 몇 가지 설정을 기기에 저장합니다: 밝은/어두운 테마, 줄당 마디 수, 메모와 밝게 한 사진의 표시 여부, NoteScan Pro 구매 여부.",
      "이는 개인정보가 아니며 앱은 이를 어디로도 보내지 않습니다. Android 백업이 켜져 있으면 Android가 앱 데이터(사진과 곡이 포함될 수 있음)를 Google 계정에 저장하지만, 이는 운영체제의 기능이지 앱의 기능이 아닙니다."
    ]},
    { h: "Google Play 일회성 구매", p: [
      "NoteScan은 무료입니다. 여러 페이지, PDF, 연습 도구는 <strong>일회성 인앱 구매</strong>(“NoteScan Pro”)로 잠금 해제됩니다. 구매는 Google Play가 처리합니다. 앱은 기기의 Play 스토어 앱에 구매 여부를 물어볼 뿐 자체 서버가 없습니다. Google 결제 라이브러리(Google Play Billing Library)에는 Android 권한 <em>인터넷</em>과 <em>네트워크 상태</em>가 포함되며, Google은 이를 통해 구매에 관한 기술적 진단 데이터를 자신에게 보낼 수 있습니다. 이 앱의 개발자는 이를 전혀 받지 않습니다.",
      "결제 데이터는 Google만 처리하며, 개발자는 이름, 주소, 결제 수단을 볼 수 없습니다. Google 개인정보처리방침이 적용됩니다: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>", "앱을 평가할 수 있는 Google Play 창이 표시될 수 있습니다. 거기에 입력한 내용은 Google Play로 직접 전송됩니다."
    ]},
    { h: "권한 한눈에 보기", ul: [
      "<strong>카메라</strong> — 악보 촬영에만 사용(위 참고).",
      "<strong>Google Play Billing</strong> — Play 스토어 앱을 통한 일회성 구매용.",
      "<strong>인터넷 및 네트워크 상태</strong> — Google 결제 및 ML Kit 라이브러리에 포함되어 구매와 Google 진단 데이터에 쓰이며, 앱 자체는 이를 통해 데이터를 보내지 않습니다."
    ], p: [
      "앱은 그 밖의 권한을 요청하지 않습니다. 광고, 개발자에 의한 분석, 개발자 서버가 없습니다. Google 구성 요소가 보내는 기술 데이터는 위의 “텍스트 인식”과 “일회성 구매”에 설명되어 있습니다."
    ]},
    { h: "어린이", p: [
      "이 앱은 모든 연령의 음악가를 위한 것입니다. 개발자는 어린이를 포함해 누구에게서도 데이터를 수집하지 않습니다."
    ]},
    { h: "오픈 소스", p: [
      "NoteScan은 AGPL-3.0 라이선스의 자유 소프트웨어입니다. 소스 코드는 공개되어 있습니다: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>"
    ]},
    { h: "방침 변경", p: [
      "앱의 작동 방식이 바뀌면 이 페이지를 업데이트하고 위의 날짜를 조정합니다."
    ]},
    { h: "개인정보 관리자", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>독일"
    ]},
    { h: "문의", p: [
      "개인정보 관련 문의에 기꺼이 답변드립니다: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.zh = {
  name: "中文", dir: "ltr",
  title: "隐私政策",
  updated: "最后更新：2026年12月26日",
  langLabel: "语言",
  footer: "NoteScan — 隐私政策",
  binding: "本译文仅为方便理解而提供，仅德语版本具有约束力。",
  facts: [
    ["照片和乐谱", "应用不会上传"],
    ["账号 / 登录", "不需要"],
    ["广告 / 开发者进行的分析", "无"],
    ["联网", "仅用于 Google Play 购买和 ML Kit 诊断"]
  ],
  sections: [
    { h: "简而言之", p: [
      "NoteScan 从照片中识别钢琴乐谱并进行播放。识别、排谱和播放完全在你的设备上完成，应用本身<strong>不发送任何数据</strong>。没有开发者服务器、没有用户账号、没有广告，开发者也不进行任何分析。开发者不收集任何个人数据。Google 的文字识别和购买组件会向 Google 发送技术诊断数据，详见下文。"
    ]},
    { h: "相机、照片和文件", p: [
      "为了拍摄乐谱，应用会请求一次<em>相机</em>权限。相机仅在拍摄界面打开时运行。"
    ], ul: [
      "你通过 Android 照片选择器从相册中选择照片。应用只能获得你选择的图片，无法访问相册的其他内容。",
      "你通过 Android 文件对话框打开 PDF 和 MusicXML 文件。应用只能获得所选文件。",
      "照片、识别出的音符、你的修改和铅笔标注仅保存在设备上应用自己的存储空间中。删除乐曲即会清除，卸载应用会删除全部内容。",
      "<strong>应用不会上传任何内容。</strong>只有当你自己分享、导出或备份，或者开启了 Android 备份时，照片和乐谱才会离开你的设备（见下文）。"
    ]},
    { h: "文字识别（Google ML Kit）", p: [
      "为读取标题、速度标记、指法、和弦符号和歌词，应用使用 Google ML Kit 文字识别。模型内置于应用中并在你的设备上运行，图片不会被发送到任何地方。",
      "据 Google 说明，ML Kit 会以加密方式向 Google 发送技术性的使用和性能数据（设备类型、应用版本、识别速度以及每次安装的随机标识符，但不包括图片或识别出的文字），用于诊断和使用情况分析。本应用的开发者不会收到其中任何数据。详情：<a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>"
    ]},
    { h: "设备上存储的数据", p: [
      "除了你的乐曲，应用还会在本地保存一些设置：浅色或深色主题、每行小节数、是否显示标注和提亮后的照片，以及是否已购买 NoteScan Pro。",
      "这些不是个人数据，应用也不会将其发送到任何地方。如果你开启了 Android 备份，Android 会将应用数据（可能包括照片和乐曲）保存到你的 Google 账号；这是操作系统的功能，而非应用的功能。"
    ]},
    { h: "通过 Google Play 一次性购买", p: [
      "NoteScan 免费。多页、PDF 和练习工具可通过<strong>一次性应用内购买</strong>（“NoteScan Pro”）解锁。购买由 Google Play 处理：应用只向你设备上的 Play 商店应用查询是否已购买——它没有自己的服务器。Google 的购买库（Google Play Billing Library）附带 Android 权限<em>互联网</em>和<em>网络状态</em>；Google 可能借此向自己发送有关购买的技术诊断数据。本应用的开发者不会收到其中任何数据。",
      "支付数据仅由 Google 处理；开发者永远看不到你的姓名、地址或支付方式。适用 Google 隐私权政策：<a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>", "可能会出现 Google Play 窗口，供你为应用评分。你在其中输入的内容会直接发送给 Google Play。"
    ]},
    { h: "权限一览", ul: [
      "<strong>相机</strong> — 仅用于拍摄乐谱，见上文。",
      "<strong>Google Play Billing</strong> — 用于通过 Play 商店应用进行一次性购买。",
      "<strong>互联网和网络状态</strong> — 随 Google 的购买库和 ML Kit 库而来，用于购买和 Google 的诊断数据；应用本身不会借此发送数据。"
    ], p: [
      "应用不请求其他权限。没有广告，也没有开发者服务器，开发者不进行任何分析。Google 组件发送的技术数据见上文“文字识别”和“一次性购买”部分。"
    ]},
    { h: "儿童", p: [
      "本应用面向各年龄段的音乐爱好者。开发者不向任何人收集数据——包括儿童。"
    ]},
    { h: "开源", p: [
      "NoteScan 是采用 AGPL-3.0 许可的自由软件。源代码公开：<a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>"
    ]},
    { h: "本政策的变更", p: [
      "如果应用的工作方式发生变化，本页面将相应更新，并调整上方日期。"
    ]},
    { h: "数据控制者", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>德国"
    ]},
    { h: "联系方式", p: [
      "欢迎咨询隐私相关问题：<a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};
