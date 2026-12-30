# Marketer assistant (gemini-3.5-flash-lite)

## PASS today

- **وش مواعيدي اليوم؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (مؤكد حضور) / https://maps.google.com/?q=24.7136,46.6753 /  / العملاء المنتظرين: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS tomorrow

- **عندي شي بكرة؟**
  - `my_viewings {"when":"TOMORROW"}`
  - الساعة 10:00 ص، أبو فهد، 0550000001، فيلا درج داخلي في الملقا، مؤكد حضوره.

## PASS sold-one

- **شقة النرجس انأجرت**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"status":"SOLD","listing_id":"e40b83d2"}`
  - isons / تم تحديث حالة شقة النرجس إلى مؤجرة.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - لقيت فلتين، فيلا الملقا وفيلا حطين. أي وحدة فيهن انباعت؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - لقيت فيلا في الملقا وفيلا في حطين، أي وحدة فيهن انباعت؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"status":"SOLD","listing_id":"7c1f09ab"}`
  - تم بيع فيلا الملقا وتحديث حالتها.

## PASS hide

- **وقف عرض شقة النرجس كم يوم**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"status":"HIDDEN","listing_id":"e40b83d2"}`
  - خفيتها.

## PASS price

- **نزل فيلا الملقا مليون وثمانمية وخمسين**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_price {"listing_id":"7c1f09ab","price":1850000}`
  - تم تخفيض سعر فيلا الملقا إلى 1,850,000 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"listing_id":"e40b83d2","price":65000}`
  - تم تعديل سعر شقة النرجس إلى 65000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `find_listings {"words":"دور الياسمين"}`
  - رقم ترخيص الإعلان (10 أرقام يبدأ بـ 7) وتاريخ انتهائه؟

## PASS add

- **[image] [image]**
  - أهلين خالد. الصور هذي لأي عقار عشان أضيفها؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"district":"الياسمين","ad_license":"7200555666","area_sqm":300,"license_expiry":"15/6/2027","property_type":"دور","rooms":4,"purpose":"SALE","price":1100000}`
  - تم إضافة الدور في الياسمين بسعر مليون ومية مع الصور.

## PASS photos-only

- **[image] [image] [image]**
  - أرسلت صور جديدة، لأي عقار تبيني أضيفها؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - تم إضافة الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"booking_id":"b58d2e17","result":"NO_SHOW"}`
  - سجلت أبو فهد لم يحضر.

## PASS waiting

- **مين ينتظرني؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور) /  / العملاء المنتظرون: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما اقدر احذف عقار من هنا، سوه من البوابة أو كلم المكتب.

