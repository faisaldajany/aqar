# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 74 of 76 scenarios (97%)**

| Metric | Value |
|---|---|
| Customer turns | 102 |
| Latency p50 / p95 | 2.0 s / 3.1 s |
| Tokens in / out | 1,126,172 / 41,125 |
| Est. cost per customer turn | 0.016 SAR (at $0.30 / $2.50 per 1M) |

| Category | Pass | Fail |
|---|---|---|
| greeting | 3 | 0 |
| qualification | 6 | 0 |
| search | 8 | 0 |
| no_match | 4 | 0 |
| location | 6 | 0 |
| budget | 5 | 0 |
| expired | 2 | 0 |
| negotiation | 5 | 0 |
| human | 3 | 0 |
| viewing | 6 | 1 |
| listing_card | 2 | 0 |
| out_of_scope | 5 | 0 |
| dialect | 4 | 0 |
| bids | 7 | 0 |
| shared_ads | 3 | 1 |
| installments | 5 | 0 |

## Failures

### book-01

- did not call book_viewing

> **العميل:** ابي أعاين فيلا الدوبلكس بالنرجس مع المسوق
>
> **الوكيل:** أهلاً بك، أنا المساعد الآلي لمكتب الأفق العقاري للوساطة العقارية (رخصة فال: 1100012345).
> 
> أبشر، عشان أقدر أحجز لك موعد معاينة مع المسوق لفيلا الدوبلكس بالنرجس، وش رقم أو اسم العقار المحدد اللي تقصده؟

> **العميل:** بكرة الساعة 5 يناسبني
>
> _tools: search_listings, get_viewing_slots_
>
> **الوكيل:** أبشر، الموعد بكرة الساعة 5 العصر متاح. تبي أحجزه لك؟

### shared-01

- did not call search_listings
- no reply contains any of [7200418836]

> **العميل:** [image] إعلان: فيلا للبيع، 5 غرف
هذي لسا موجودة؟
>
> **الوكيل:** هلا بك! أنا المساعد الآلي لمكتب الأفق العقاري للوساطة العقارية (رخصة فال: 1100012345).
> ما قدرت أقرأ الصورة زين، وش العقار والحي اللي تبحث عنه عشان أشيك لك عليه؟

