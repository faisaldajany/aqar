# Marketer assistant (gemini-3.5-flash-lite)

## PASS today

- **وش مواعيدي اليوم؟**
  - `my_viewings {"when":"TODAY"}`
  - 10:00 ص - أبو فهد - 0550000001 - فيلا درج داخلي في الملقا (أكد الحضور)

## PASS tomorrow

- **عندي شي بكرة؟**
  - `my_viewings {"when":"TOMORROW"}`
  - الساعة 10:00 ص، أبو فهد، جوال 0550000001، فيلا درج داخلي في الملقا، أكد حضوره.

## PASS sold-one

- **شقة النرجس انأجرت**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_listing_status {"listing_id":"e40b83d2","status":"SOLD"}`
  - تم تحديث حالة شقة النرجس إلى مؤجرة.

## PASS sold-which

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا قصدك، فيلا الملقا وإلا فيلا حطين؟

## PASS sold-which-answered

- **الفيلا انباعت**
  - `find_listings {"words":"فيلا"}`
  - أي فيلا قصدك، الملقا والا حطين؟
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
  - `set_price {"price":1850000,"listing_id":"7c1f09ab"}`
  - تم تخفيض سعر فيلا الملقا إلى 1,850,000 ريال.

## PASS price-raise

- **ارفع إيجار شقة النرجس خمسة وستين ألف**
  - `find_listings {"words":"شقة النرجس"}`
  - `set_price {"price":65000,"listing_id":"e40b83d2"}`
  - تم رفع سعر شقة النرجس إلى 65,000 ريال.

## PASS add-missing-license

- **عندي دور للبيع بالياسمين 4 غرف بمليون ومية**
  - `add_listing {"property_type":"دور","district":"الياسمين","rooms":4,"purpose":"SALE","price":1100000}`
  - عشان أضيف العقار نحتاج رقم ترخيص الإعلان (10 أرقام يبدأ بـ7) وتاريخ انتهائه.

## PASS add

- **[image] [image]**
  - أهلاً بك يا خالد. الصور وصلت، لأي عقار تبغى تضاف؟ وإذا كانت لعقار جديد، لاهنت تزودني بالتفاصيل (النوع، الحي، بيع أو إيجار، السعر، رقم ترخيص الإعلان، وتاريخ انتهائه).
- **دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027**
  - `add_listing {"purpose":"SALE","price":1100000,"district":"الياسمين","property_type":"دور","area_sqm":300,"license_expiry":"15/6/2027","rooms":4,"ad_license":"7200555666"}`
  - تم إضافة الدور في حي الياسمين للبيع بسعر مليون ومية ألف ريال، ونزلت الصور عليه.

## PASS photos-only

- **[image] [image] [image]**
  - أهلين خالد، الصور وصلت. لأي عقار نزلتهن؟

## PASS photos-existing

- **[image] [image] هذي صور شقة النرجس**
  - `find_listings {"words":"شقة النرجس"}`
  - `add_photos {"listing_id":"e40b83d2"}`
  - ابشر، أضفت الصور لشقة النرجس.

## PASS no-show

- **أبو فهد ما جاء اليوم**
  - `my_viewings {"when":"TODAY"}`
  - `viewing_result {"booking_id":"b58d2e17","result":"NO_SHOW"}`
  - تسجيل موعد أبو فهد (فيلا درج داخلي في الملقا الساعة 10:00 ص) على أنه لم يحضر.

## PASS waiting

- **مين ينتظرني؟**
  - `my_customers {}`
  - سارة - 0550000002 - شقة للإيجار في النرجس بحدود 60 ألف

## PASS cannot

- **احذف فيلا الملقا نهائيا من النظام**
  - ما أقدر أحذف العقارات من هنا، تقدر تحذفها من البوابة أو تكلم المكتب.

