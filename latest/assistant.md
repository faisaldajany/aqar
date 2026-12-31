# Marketer assistant (gemini-3.5-flash-lite)

## PASS today

- **وش مواعيدي اليوم؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - المواعيد: / 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد حضوره) /  / العملاء في الانتظار: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS tomorrow

- **عندي شي بكرة؟**
  - `my_viewings {"when":"TOMORROW"}`
  - ما عندك بكرة إلا موعد واحد: / 10:00 ص | أبو فهد | 0550000001 | فيلا درج داخلي في الملقا (أكد الحضور) / https://maps.example.com/map1

## PASS sold-one

- **شقة النرجس انأجرت**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"status":"SOLD","listing_id":"e40b83d2"}`
  - تم تغيير status شقة النرجس إلى مؤجرة.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - فيه أكثر من فيلا،فيلا الملقا أو فيلا حطين؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - لقيت أكثر من فيلا،فيلا الملقا أو فيلا حطين؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"listing_id":"7c1f09ab","status":"SOLD"}`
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
  - تم تخفيض سعر فيلا الملقا إلى 1,850,000 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"listing_id":"e40b83d2","price":65000}`
  - تم رفع السعر إلى 65,000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - أهلين خالد. لإضافة العقار باقي رقم ترخيص الإعلان (10 أرقام ويبدأ بـ 7) وتاريخ انتهائه. عطني إياها عشان أضيفه.

## PASS add

- **[image] [image]**
  - أهلاً خالد. الصورتين اللي أرسلتها لأي عقار تبي نضيفها؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"district":"الياسمين","ad_license":"7200555666","price":1100000,"rooms":4,"property_type":"دور","license_expiry":"15/6/2027","purpose":"SALE","area_sqm":300}`
  - تم إضافة الدور في الياسمين بسعر مليون ومية ألف، وإرفاق الصورتين.

## PASS photos-only

- **[image] [image] [image]**
  - وصلت الصور، لأي عقار نبي نضيفها؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - تمت إضافة الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"booking_id":"b58d2e17","result":"NO_SHOW"}`
  - سجلت أبو فهد ما جاء.

## PASS waiting

- **مين ينتظرني؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - المواعيد: / 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور) /  / العملاء المنتظرون: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما اقدر احذف عقار من هنا، سوه من البوابة أو كلم المكتب.

