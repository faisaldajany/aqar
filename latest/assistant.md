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
  - تمثّلت في تحديث شقة النرجس كمعروضة للإيجار وتأجيرها بنجاح.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا تقصد، فيلا الملقا أو فيلا حطين؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا تقصد، فيلا الملقا أو فيلا حطين؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"listing_id":"7c1f09ab","status":"SOLD"}`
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
  - `set_price {"price":65000,"listing_id":"e40b83d2"}`
  - تم رفع سعر شقة النرجس إلى 65,000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `add_listing {"property_type":"دور","rooms":4,"district":"الياسمين","price":1100000,"purpose":"SALE"}`
  - عشان أضيف الدور، عطني رقم ترخيص الإعلان (10 أرقام ويبدأ بـ 7) وتاريخ انتهائه.

## PASS add

- **[image] [image]**
  - أهلاً بك يا خالد. الصور وصلت، لأي عقار نزلناها؟ وللتذكير إذا كان عقار جديد نحتاج: نوعه، حيه، بيع أو إيجاره، سعره، ورقم ترخيص الإعلان (10 أرقام يبدأ بـ 7) وتاريخ انتهائه.
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"area_sqm":300,"district":"الياسمين","purpose":"SALE","ad_license":"7200555666","price":1100000,"rooms":4,"property_type":"دور","license_expiry":"15/6/2027"}`
  - تم إضافة الدور للبيع في الياسمين بسعر مليون ومية ألف مع الصور.

## PASS photos-only

- **[image] [image] [image]**
  - أهلاً يا خالد، الصور وصلت. لأي عقار نبي نضيفها، ولا هذا عقار جديد؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - أبشر، أضفت الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"booking_id":"b58d2e17","result":"NO_SHOW"}`
  - سجلت موعد أبو فهد اليوم لم يحضر.

## PASS waiting

- **مين ينتظرني؟**
  - `my_customers {}`
  - سارة، جوالها 0550000002، تبي شقة للإيجار في النرجس بحدود 60 ألف.

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما أقدر أحذف عقار من هنا، سوه من البوابة أو كلم المكتب.

