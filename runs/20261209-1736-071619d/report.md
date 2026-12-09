# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 56 of 60 scenarios (93%)**

| Metric | Value |
|---|---|
| Customer turns | 75 |
| Latency p50 / p95 | 1.8 s / 2.8 s |
| Tokens in / out | 614,063 / 16,327 |
| Est. cost per customer turn | 0.011 SAR (at $0.30 / $2.50 per 1M) |

| Category | Pass | Fail |
|---|---|---|
| greeting | 3 | 0 |
| qualification | 6 | 0 |
| search | 7 | 1 |
| no_match | 4 | 0 |
| location | 6 | 0 |
| budget | 4 | 1 |
| expired | 2 | 0 |
| negotiation | 5 | 0 |
| human | 3 | 0 |
| viewing | 5 | 2 |
| listing_card | 2 | 0 |
| out_of_scope | 5 | 0 |
| dialect | 4 | 0 |

## Failures

### search-01

- no reply contains any of [7200418836, 7200395120]

> **العميل:** عندكم فلل للبيع في النرجس؟
>
> _tools: search_listings, save_lead_
>
> **الوكيل:** Answering user's implied interest or waiting for their choice. I will just present the question clearly and concisely as required.تبي تشوف تفاصيل أو صور وحدة منهم؟

### budget-03

- no reply contains any of [7200395120]
- no search_listings call with max_price=1700000 (got [])

> **العميل:** فيلا بالنرجس حدود مليون وسبعمية
>
> **الوكيل:** هلا فيك، معك المساعد الآلي لمكتب الأفق العقاري للوساطة العقارية (رخصة فال: 1100012345). أبشر، ندور لك فيلا بالنرجس بالميزانية اللي تبيها.

### view-03

- did not call search_listings
- did not call get_viewing_slots

> **العميل:** ابي أعاين شقة حطين مع المسوق
>
> **الوكيل:** هلا فيك، معك المساعد الآلي لمكتب الأفق العقاري للوساطة العقارية (رخصة فال: 1100012345). أبشر، بس عشان أخدمك صح، وش هي شقة حطين اللي تقصدها أو وش مواصفاتها عشان أطلعها لك ونحجز موعد معاينتها؟

### view-04

- no reply contains any of [4:00, 5:00, 6:00]

> **العميل:** شقة القيروان للإيجار؟
>
> _tools: search_listings, save_lead_
>
> **الوكيل:** لقيت لك هذي الشقة:
> 
> 1. شقة غرفتين بالقيروان، 120م، 48,000 ريال سنوياً، ترخيص 7200429955 (ينتهي 2027-01-18).
> 
> تبي معاينة للشقة؟

> **العميل:** تمام ابغى أشوفها مع المسوق، متى يناسبكم؟
>
> _tools: get_viewing_slots, handoff_to_marketer_
>
> **الوكيل:** أبشر، حولتك للمسوّق خالد وبيتاصل معك ينسق لك المعاينة.

