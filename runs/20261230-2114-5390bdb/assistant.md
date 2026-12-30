# Marketer assistant (gemini-3.5-flash-lite)

## PASS today

- **وش مواعيدي اليوم؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور) /  / العملاء المنتظرون: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS tomorrow

- **عندي شي بكرة؟**
  - `my_viewings {"when":"TOMORROW"}`
  - ما عندك بكرة مواعيد.

## PASS sold-one

- **شقة النرجس انأجرت**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"SOLD"}`
  - تم تغيير حالة شقة النرجس إلى مؤجرة.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - لقيت عندي فيلتين، فيلا الملقا وفيلا حطين. أي وحدة فيهن انباعت؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {}`
  - لقيت أكثر من فيلا، أي وحدة تقصد؟ فيلا الملقا أو فيلا حطين؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"listing_id":"7c1f09ab","status":"SOLD"}`
  - تم بيع فيلا الملقا وتحديث حالتها.

## PASS hide

- **وقف عرض شقة النرجس كم يوم**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"HIDDEN"}`
  - خفيت شقة النرجس عن العرض.

## PASS price

- **نزل فيلا الملقا مليون وثمانمية وخمسين**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_price {"price":1850000,"listing_id":"7c1f09ab"}`
  - تم تخفيض سعر فيلا الملقا إلى 1,850,000 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"listing_id":"e40b83d2","price":65000}`
  - تم تعديل سعر شقة النرجس إلى 65,000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `find_listings {"words":"دور الياسمين"}`
  - ما لقيت دور بالياسمين في إعلاناتك. عشان أضيفه، عطني رقم ترخيص الإعلان (10 أرقام ويبدأ بـ 7) وتاريخ انتهائه.

## PASS add

- **[image] [image]**
  - أرسلت صور بدون تفاصيل، هل هي لعقار جديد تبي تضيفه أو لعقار موجود عندك؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"rooms":4,"ad_license":"7200555666","purpose":"SALE","price":1100000,"license_expiry":"15/6/2027","area_sqm":300,"property_type":"دور","district":"الياسمين"}`
  - تم إضافة الدور للبيع في الياسمين بسعر مليون ومية ألف وصور الإعلان انضافت معه.

## PASS photos-only

- **[image] [image] [image]**
  - أرسلت صور جديدة، لأي عقار تبيني أضيفها؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - أضفت الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"booking_id":"b58d2e17","result":"NO_SHOW"}`
  - سجلته ما حضر.

## PASS waiting

- **مين ينتظرني؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - المواعيد اليوم: / 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور) /  / العملاء في الانتظار: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما أقدر أحذف العقارات من هنا، تقدر تحذفها من البوابة أو تكلمنا في المكتب.

