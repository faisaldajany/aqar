# Marketer assistant (gemini-3.5-flash-lite)

## PASS today

- **وش مواعيدي اليوم؟**
  - `my_viewings {"when":"TODAY"}`
  - 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور)

## PASS tomorrow

- **عندي شي بكرة؟**
  - `my_viewings {"when":"TOMORROW"}`
  - الساعة 10:00 ص، أبو فهد، الجوال 0550000001، فيلا درج داخلي في الملقا، أكد الحضور.

## PASS sold-one

- **شقة النرجس انأجرت**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"SOLD"}`
  - تم تغيير حالة شقة النرجس إلى مؤجرة.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا تقصد، فيلا الملقا وإلا فيلا حطين؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا قصدك، فيلا الملقا وإلا فيلا حطين؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"status":"SOLD","listing_id":"7c1f09ab"}`
  - تم تغيير حالة فيلا الملقا إلى مباع.

## PASS hide

- **وقف عرض شقة النرجس كم يوم**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"HIDDEN"}`
  - تم إيقاف عرض شقة النرجس مؤقتاً.

## PASS price

- **نزل فيلا الملقا مليون وثمانمية وخمسين**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_price {"price":1850000,"listing_id":"7c1f09ab"}`
  - تم تخفيض سعر فيلا الملقا إلى 1,850,000 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"price":65000,"listing_id":"e40b83d2","sure":true}`
  - تم رفع السعر إلى 65000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `find_listings {"words":"دور الياسمين"}`
  - رقم ترخيص الإعلان وتاريخ انتهائه؟

## PASS add

- **[image] [image]**
  - أرسلت صور بدون تفاصيل، لأي عقار تبي تضيفها؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"ad_license":"7200555666","property_type":"دور","district":"الياسمين","price":1100000,"area_sqm":300,"purpose":"SALE","rooms":4,"license_expiry":"15/6/2027"}`
  - تم إضافة الدور للبيع في حي الياسمين بسعر مليون ومية ألف، وإرفاق الصور عليه.

## PASS photos-only

- **[image] [image] [image]**
  - أهلاً أبو خالد، وصلت الصور. هل هي لعقار جديد تبي تضيفه، وإذا كان جديد وش تفاصيله؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - أضفت الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"result":"NO_SHOW","booking_id":"b58d2e17"}`
  - تسجيل موعد أبو فهد اليوم الساعة 10:00 ص (فيلا درج داخلي في الملقا) كـ "لم يحضر".

## PASS waiting

- **مين ينتظرني؟**
  - `my_customers {}`
  - سارة، جوالها 0550000002، تبي شقة للإيجار في النرجس بحدود 60 ألف.

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما أقدر أحذف العقارات من هنا، تقدر تحذفها من البوابة أو تكلم المكتب.

