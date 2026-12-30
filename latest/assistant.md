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
  - تم تغيير حالة شقة النرجس إلى مؤجرة.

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
  - تم بيع فيلا الملقا وتحديث حالتها.

## PASS hide

- **وقف عرض شقة النرجس كم يوم**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"HIDDEN"}`
  - تم إيقاف عرض شقة النرجس مؤقتاً.

## PASS price

- **نزل فيلا الملقا مليون وثمانمية وخمسين**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_price {"listing_id":"7c1f09ab","price":1850000}`
  - تم تخفيض سعر فيلا الملقا إلى 1,850,000 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"listing_id":"e40b83d2","price":65000}`
  - تم رفع سعر شقة النرجس إلى 65000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `find_listings {"words":"دور الياسمين"}`
  - أعطني رقم ترخيص الإعلان وتاريخ انتهائه عشان أضيفه.

## PASS add

- **[image] [image]**
  - أهلاً يا خالد، الصور وصلت. لأي عقار تبيني أضيفها، ولا هذا عقار جديد تبي تضيفه؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"price":1100000,"property_type":"دور","ad_license":"7200555666","rooms":4,"license_expiry":"15/6/2027","district":"الياسمين","area_sqm":300,"purpose":"SALE"}`
  - تم إضافة الدور للبيع في الياسمين بسعر مليون ومية ألف مع الصور.

## PASS photos-only

- **[image] [image] [image]**
  - هلا خالد، هذي الصور لأي عقار جديد ولا تبي أضيفها لعقار موجود؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - أشرت الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"booking_id":"b58d2e17","result":"NO_SHOW"}`
  - تسجيل، أبو فهد ما جاء.

## PASS waiting

- **مين ينتظرني؟**
  - `my_customers {}`
  - سارة، جوالها 0550000002، تحتاج شقة للإيجار في النرجس بحدود 60 ألف.

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما أقدر أحذف العقارات من هنا، تقدر تحذفها من البوابة أو تكلم المكتب.

