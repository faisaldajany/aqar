# Marketer assistant (gemini-3.5-flash-lite)

## PASS today

- **وش مواعيدي اليوم؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور) /  / العملاء المنتظرون: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS tomorrow

- **عندي شي بكرة؟**
  - `my_viewings {"when":"TOMORROW"}`
  - الساعة 10:00 ص، أبو فهد، جوال 0550000001، فيلا درج داخلي في الملقا، أكد حضوره. / رابط الخريطة: https://maps.example.com

## PASS sold-one

- **شقة النرجس انأجرت**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"SOLD"}`
  - تم تغيير حالة شقة النرجس إلى مؤجرة.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - فيه أكثر من فيلا،فيلا الملقا أو فيلا حطين؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - لقيت عندي فلتين: فيلا الملقا وفيلا حطين. أي وحدة فيهن انباعت؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"listing_id":"7c1f09ab","status":"SOLD"}`
  - تم بيع فيلا الملقا وتحديث حالتها.

## PASS hide

- **وقف عرض شقة النرجس كم يوم**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"HIDDEN"}`
  - ابشر، خفيت شقة النرجس مؤقتاً.

## PASS price

- **نزل فيلا الملقا مليون وثمانمية وخمسين**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_price {"listing_id":"7c1f09ab","price":1850000}`
  - تم تخفيض سعر فيلا الملقا إلى 1,850,000 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"listing_id":"e40b83d2","price":65000}`
  - تم رفع إيجار شقة النرجس إلى 65,000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `add_listing {"property_type":"دور","purpose":"SALE","price":1100000,"district":"الياسمين","rooms":4}`
  - عطني رقم ترخيص الإعلان (10 أرقام يبدأ بـ7) وتاريخ انتهائه.

## PASS add

- **[image] [image]**
  - أرسلت صور بدون تفاصيل، هل هي لعقار جديد تبي تضيفه أو لعقار موجود عندك؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"district":"الياسمين","area_sqm":300,"rooms":4,"property_type":"دور","price":1100000,"ad_license":"7200555666","license_expiry":"15/6/2027","purpose":"SALE"}`
  - تم إضافة الدور في الياسمين للبيع بسعر مليون ومية ألف، ونزلت الصور عليه.

## PASS photos-only

- **[image] [image] [image]**
  - أهلين خالد، الصور وصلت. لأي عقار نبي نضيفها؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - أضفت الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"result":"NO_SHOW","booking_id":"b58d2e17"}`
  - سجلت أبو فهد لم يحضر.

## PASS waiting

- **مين ينتظرني؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور) /  / العملاء المنتظرون: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما أقدر أحذف أي عقار من هنا، سوه من البوابة أو كلم المكتب.

