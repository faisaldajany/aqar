# Marketer assistant (gemini-3.5-flash-lite)

## PASS today

- **وش مواعيدي اليوم؟**
  - `my_viewings {"when":"TODAY"}`
  - 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور)

## PASS tomorrow

- **عندي شي بكرة؟**
  - `my_viewings {"when":"TOMORROW"}`
  - ما عندك مواعيد بكرة.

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
  - أي فيلا تقصد، فيلا الملقا أو فيلا حطين؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"status":"SOLD","listing_id":"7c1f09ab"}`
  - تم تغيير حالة فيلا الملقا إلى مباع.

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
  - رقم ترخيص الإعلان (يبدأ بـ7 ويتكون من 10 أرقام) وتاريخ انتهائه؟

## PASS add

- **[image] [image]**
  - أهلاً يا خالد، الصور وصلت. لأي عقار تبيني أضيفها، ولا هذا عقار جديد؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"property_type":"دور","district":"الياسمين","area_sqm":300,"license_expiry":"15/6/2027","price":1100000,"ad_license":"7200555666","purpose":"SALE","rooms":4}`
  - تم إضافة الدور في الياسمين بسعر مليون ومية ألف مع الصورتين.

## PASS photos-only

- **[image] [image] [image]**
  - هلا خالد، هذي الصور لأي عقار جديد ولا تبي أضيفها لعقار موجود؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - ابشر، أضفت الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"result":"NO_SHOW","booking_id":"b58d2e17"}`
  - تم تسجيل موعد أبو فهد اليوم (فيلا درج داخلي في الملقا) كـ "لم يحضر".

## PASS waiting

- **مين ينتظرني؟**
  - `my_customers {}`
  - سارة، جوالها 0550000002، تبي شقة للإيجار في النرجس بحدود 60 ألف.

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما اقدر احذف عقار من هنا، سوه من البوابة أو كلم المكتب.

