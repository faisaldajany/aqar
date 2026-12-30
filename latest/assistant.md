# Marketer assistant (gemini-3.5-flash-lite)

## PASS today

- **وش مواعيدي اليوم؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور) /  / العملاء بانتظارك: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS tomorrow

- **عندي شي بكرة؟**
  - `my_viewings {"when":"TOMORROW"}`
  - الموعد: / 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد حضوره)

## PASS sold-one

- **شقة النرجس انأجرت**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"SOLD"}`
  - تم إيقاف عرض شقة النرجس وتغيير حالتها إلى مؤجرة.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - لقيت أكثر من فيلا،فيلا الملقا أو فيلا حطين؟ أي وحدة انباعت؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {}`
  - عندك أكثر من فيلا، أي وحدة تقصد؟ فيلا الملقا ولا فيلا حطين؟
- **اللي بالملقا**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_listing_status {"listing_id":"7c1f09ab","status":"SOLD"}`
  - تم بيع فيلا الملقا وتحديث حالتها.

## PASS hide

- **وقف عرض شقة النرجس كم يوم**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"HIDDEN"}`
  - خفيت شقة النرجس مؤقتاً.

## PASS price

- **نزل فيلا الملقا مليون وثمانمية وخمسين**
  - `find_listings {"words":"فيلا الملقا"}`
  - `set_price {"price":1850000,"listing_id":"7c1f09ab"}`
  - تم تخفيض سعر فيلا الملقا إلى 1,850,000 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"price":65000,"listing_id":"e40b83d2"}`
  - تم تعديل سعر شقة النرجس إلى 65,000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `add_listing {"rooms":4,"district":"الياسمين","property_type":"دور","price":1100000,"purpose":"SALE"}`
  - رقم ترخيص الإعلان وتاريخ انتهائه ضرورية، عطني إياها عشان أضيف الدور.

## PASS add

- **[image] [image]**
  - أهلين خالد. الصور هذي لأي عقار عشان أضيفها؟
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"ad_license":"7200555666","license_expiry":"15/6/2027","rooms":4,"property_type":"دور","district":"الياسمين","purpose":"SALE","price":1100000,"area_sqm":300}`
  - أبشر يا خالد، تمت إضافة الدور في الياسمين بالصور والسعر مليون ومية ألف.

## PASS photos-only

- **[image] [image] [image]**
  - وصلت الصور، لأي عقار نبي نضيفها، ولا هذا عقار جديد؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - ابشر، ضفت الصور على شقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"result":"NO_SHOW","booking_id":"b58d2e17"}`
  - سجلت أبو فهد ما جاء.

## PASS waiting

- **مين ينتظرني؟**
  - `my_viewings {"when":"TODAY"}`
  - `my_customers {}`
  - المواعيد: / 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور) /  / العملاء المنتظرين: / سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما اقدر احذف عقار من هنا، سوه من البوابة أو كلم المكتب.

