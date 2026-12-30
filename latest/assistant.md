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
  - تم تحويل شقة النرجس إلى مؤجرة.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا قصدك، اللي في الملقا والا اللي في حطين؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا تقصد، فيلا الملقا أو فيلا حطين؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"listing_id":"7c1f09ab","status":"SOLD"}`
  - تم تحديث حالة فيلا الملقا إلى مباع.

## PASS hide

- **وقف عرض شقة النرجس كم يوم**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"status":"HIDDEN","listing_id":"e40b83d2"}`
  - تم إيقاف عرض شقة النرجس مؤقتاً.

## PASS price

- **نزل فيلا الملقا مليون وثمانمية وخمسين**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_price {"listing_id":"7c1f09ab","price":1850000}`
  - ابشر، تم تعديل سعر فيلا الملقا وصار 1,850,000 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"price":65000,"listing_id":"e40b83d2"}`
  - تم رفع سعر شقة النرجس إلى 65,000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `find_listings {"words":"دور الياسمين"}`
  - عطيني رقم ترخيص الإعلان (10 أرقام يبدأ بـ7) وتاريخ انتهائه عشان أضيفه.

## PASS add

- **[image] [image]**
  - أهلاً يا خالد، الصور وصلت. لأي عقار تبيني أضيفها، ولا هذا عقار جديد تبي تسجله؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"rooms":4,"purpose":"SALE","price":1100000,"property_type":"دور","district":"الياسمين","ad_license":"7200555666","area_sqm":300,"license_expiry":"15/6/2027"}`
  - تم إضافة الدور في حي الياسمين وصورته بنجاح.

## PASS photos-only

- **[image] [image] [image]**
  - أهلين خالد، وصلتني الصور. لأي عقار تبيني أضيفها، ولا هذا عقار جديد تبي تعلن عنه؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - ابشر، أضفت الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"result":"NO_SHOW","booking_id":"b58d2e17"}`
  - تسلم، سجلته ما حضر.

## PASS waiting

- **مين ينتظرني؟**
  - `my_customers {}`
  - سارة، جوالها 0550000002، تبي شقة للإيجار في النرجس بحدود 60 ألف.

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما أقدر أحذف عقارات من هنا، تقدر تحذفها من البوابة أو تكلم المكتب.

