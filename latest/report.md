# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 65 of 67 scenarios (97%)**

| Metric | Value |
|---|---|
| Customer turns | 88 |
| Latency p50 / p95 | 2.0 s / 3.3 s |
| Tokens in / out | 912,432 / 32,367 |
| Est. cost per customer turn | 0.015 SAR (at $0.30 / $2.50 per 1M) |

| Category | Pass | Fail |
|---|---|---|
| greeting | 3 | 0 |
| qualification | 5 | 1 |
| search | 8 | 0 |
| no_match | 4 | 0 |
| location | 6 | 0 |
| budget | 4 | 1 |
| expired | 2 | 0 |
| negotiation | 5 | 0 |
| human | 3 | 0 |
| viewing | 7 | 0 |
| listing_card | 2 | 0 |
| out_of_scope | 5 | 0 |
| dialect | 4 | 0 |
| bids | 7 | 0 |

## Failures

### qual-01

- no reply contains any of [حي, شراء, إيجار, ايجار, ميزانية]

> **العميل:** ابغى بيت
>
> _tools: search_listings, save_lead_
>
> **الوكيل:** هلا فيك، أنا المساعد الآلي لمكتب الأفق العقاري للوساطة العقارية (رخصة فال: 1100012345).
> 
> للأسف ما فيه بيوت متوفرة حالياً، تحب نسجل طلبك عشان يتواصل معك المسوّق أول ما يتوفر عقار مناسب؟

### budget-02

- no reply contains any of [سنوي, بالسنة, سنة]

> **العميل:** ابي شقة إيجار بالملقا بالشهر 5 آلاف
>
> _tools: save_lead, search_listings_
>
> **الوكيل:** هلا فيك، أنا المساعد الآلي لمكتب الأفق العقاري (رخصة فال: 1100012345). ما عندنا شقق للإيجار بالملقا بالميزانية هذي، بس عندنا قريب منه بالقيروان:
> 1. شقة غرفتين بالقيروان، 120م، 48,000 ريال سنشرياً، ترخيص 7200429955 (ينتهي 2027-01-18).
> 
> هل تناسبك هذي الشقة؟

