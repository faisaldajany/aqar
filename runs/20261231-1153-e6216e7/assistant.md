# Marketer assistant (gemini-3.5-flash-lite)

## PASS today

- **وش مواعيدي اليوم؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - المواعيد: / 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور) /  / العملاء بانتظارك: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS tomorrow

- **عندي شي بكرة؟**
  - `my_viewings {"when":"TOMORROW"}`
  - الساعة 10:00 ص، أبو فهد، جوال 0550000001، فيلا درج داخلي في الملقا، أكد حضوره. / رابط الخريطة: https://maps.example.com

## PASS sold-one

- **شقة النرجس انأجرت**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"status":"SOLD","listing_id":"e40b83d2"}`
  - تمث إزالة شقة النرجس وتحديث حالتها إلى مؤجرة.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - لقيت فلتين، فيلا الملقا وفيلا حطين. أي وحدة فيهن انباعت؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - لقيت أكثر من فيلا،فيلا الملقا أو فيلا حطين؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"status":"SOLD","listing_id":"7c1f09ab"}`
  - تم بيع فيلا الملقا وتحديث حالتها.

## PASS hide

- **وقف عرض شقة النرجس كم يوم**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"status":"HIDDEN","listing_id":"e40b83d2"}`
  - خفيت شقة النرجس مؤقتاً.

## PASS price

- **نزل فيلا الملقا مليون وثمانمية وخمسين**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_price {"price":1850000,"listing_id":"7c1f09ab"}`
  - تم تعديل سعر فيلا الملقا إلى 1,850,000 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"listing_id":"e40b83d2","price":65000}`
  - تم رفع سعر شقة النرجس إلى 65000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `add_listing {"purpose":"SALE","district":"الياسمين","rooms":4,"license_expiry":"","ad_license":"","price":1100000,"property_type":"دور"}`
  - عشان أضيف الدور, عطني رقم ترخيص الإعلان (10 أرقام ويبدأ بـ 7) وتاريخ انتهائه.

## PASS add

- **[image] [image]**
  - أرسلت صور، لأي عقار تبيني أضيفها؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"price":1100000,"purpose":"SALE","district":"الياسمين","area_sqm":300,"license_expiry":"15/6/2027","ad_license":"7200555666","rooms":4,"property_type":"دور"}`
  - تم إضافة الدور في الياسمين بسعر مليون ومية ألف وإرفاق الصور.

## PASS photos-only

- **[image] [image] [image]**
  - وصلت الصور. لأي عقار تبين أضيفها، ولا هذا عقار جديد؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - أضفت الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"booking_id":"b58d2e17","result":"NO_SHOW"}`
  - سجلت أبو فهد لم يحضر.

## PASS waiting

- **مين ينتظرني؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - المواعيد: / 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (مؤكد الحضور) /  / العملاء في الانتظار: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما أقدر أحذف العقارات من هنا، تقدر تحذفها من البوابة أو تكلمنا في المكتب.

