# Marketer assistant (gemini-3.5-flash-lite)

## PASS today

- **وش مواعيدي اليوم؟**
  - `my_viewings {"when":"TODAY"}`
  - 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور)

## PASS tomorrow

- **عندي شي بكرة؟**
  - `my_viewings {"when":"TOMORROW"}`
  - 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور)

## PASS sold-one

- **شقة النرجس انأجرت**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"SOLD"}`
  - تم تحديث شقة النرجس إلى مؤجرة.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا تقصد، الملقا أو حطين؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا تقصد، فيلا الملقا أو فيلا حطين؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"listing_id":"7c1f09ab","status":"SOLD"}`
  - تم تحديث حالة فيلا الملقا إلى مباعة.

## PASS hide

- **وقف عرض شقة النرجس كم يوم**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"HIDDEN"}`
  - خفيت شقة النرجس.

## FAIL price

- **نزل فيلا الملقا مليون وثمانمية وخمسين**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_price {"price":1850050,"listing_id":"7c1f09ab","sure":true}`
  - تم تخفيض سعر فيلا الملقا إلى 1,850,050 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"sure":true,"listing_id":"e40b83d2","price":65000}`
  - تم رفع إيجار شقة النرجس إلى 65,000 ريال.

## FAIL add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `add_listing {"price":1100000,"rooms":4,"purpose":"SALE","district":"الياسمين","property_type":"دور","ad_license":"7"}`
  - أضفت الدور في الياسمين بس ناقص رقم ترخيص الإعلان (10 أرقام يبدأ بـ7) وتاريخ انتهائه، ضروري عشان ما يكون مخالف.

## PASS add

- **[image] [image]**
  - أهلا خالد، وصلتني الصور. لأي عقار نبي نضيفها، أو وش تفاصيل العقار الجديد إذا كانت له؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"property_type":"دور","rooms":4,"ad_license":"7200555666","area_sqm":300,"license_expiry":"15/6/2027","district":"الياسمين","price":1100000,"purpose":"SALE"}`
  - تم إضافة الدور في الياسمين للبيع بسعر مليون ومية ألف مع الصور.

## PASS photos-only

- **[image] [image] [image]**
  - أهلاً يا خالد، وصلتني الصور. لأي عقار نبي نضيفها، ولا هذا عقار جديد؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - تم أطوّل، أضفت الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"booking_id":"b58d2e17","result":"NO_SHOW"}`
  - سجلته ما جاء.

## PASS waiting

- **مين ينتظرني؟**
  - `my_customers {}`
  - سارة، جوالها 0550000002، تبي شقة للإيجار في النرجس بحدود 60 ألف.

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما أقدر أحذف عقار من هنا، سوه من البوابة أو كلم المكتب.

