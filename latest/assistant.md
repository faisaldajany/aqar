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
  - `set_listing_status {"status":"SOLD","listing_id":"e40b83d2"}`
  - تم تحديث شقة النرجس وصارت مؤجرة.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا تقصد، فيلا الملقا وإلا فيلا حطين؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا تقصد، فيلا الملقا وإلا فيلا حطين؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"status":"SOLD","listing_id":"7c1f09ab"}`
  - تم تحديث حالة فيلا الملقا إلى مباعة.

## PASS hide

- **وقف عرض شقة النرجس كم يوم**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"status":"HIDDEN","listing_id":"e40b83d2"}`
  - تم إيقاف عرض شقة النرجس مؤقتا.

## PASS price

- **نزل فيلا الملقا مليون وثمانمية وخمسين**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_price {"listing_id":"7c1f09ab","price":1850000}`
  - تم تخفيض سعر فيلا الملقا إلى 1,850,000 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"price":65000,"listing_id":"e40b83d2"}`
  - تم رفع سعر شقة النرجس إلى 65,000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `find_listings {"words":"دور الياسمين"}`
  - وين رقم ترخيص الإعلان وتاريخ انتهائه؟

## PASS add

- **[image] [image]**
  - أهلاً خالد، وصلتني الصور. لأي عقار أضيفها؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"rooms":4,"purpose":"SALE","property_type":"دور","price":1100000,"district":"الياسمين","ad_license":"7200555666","license_expiry":"15/6/2027","area_sqm":300}`
  - تم إضافة دور للبيع في الياسمين بسعر مليون ومية ألف وتضمنت الصور اللي أرسلتها.

## PASS photos-only

- **[image] [image] [image]**
  - أهلاً يا خالد، الصور وصلت. لأي عقار نبي نضيفها، أو وش تفاصيله إذا كان عقار جديد؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - أشرت الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"booking_id":"b58d2e17","result":"NO_SHOW"}`
  - تسلم، سجلته ما حضر.

## PASS waiting

- **مين ينتظرني؟**
  - `my_customers {}`
  - سارة، جوالها 0550000002، تحتاج شقة للإيجار في النرجس بحدود 60 ألف.

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما أقدر أحذف العقارات من هنا، تقدر تحذفها من البوابة أو تكلم المكتب.

