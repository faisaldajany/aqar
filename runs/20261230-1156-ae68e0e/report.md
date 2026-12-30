# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 65 of 67 scenarios (97%)**

| Metric | Value |
|---|---|
| Customer turns | 88 |
| Latency p50 / p95 | 1.9 s / 3.1 s |
| Tokens in / out | 914,913 / 29,891 |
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
> _tools: save_lead, search_listings_
>
> **الوكيل:** هلا بك، أنا المساعد الآلي لمكتب الأفق العقاري (رخصة فال: 1100012345). أبشر، هذه بعض الفلل المتوفرة للبيع:
> 
> 1. فيلا دوبلكس بالنرجس، 312م، 1,780,000 ريال، ترخيص 7200395120 (ينتهي 2027-05-31).
> 2. فيلا درج داخلي بالنرجس، 375م، 1,950,000 ريال، ترخيص 7200418836 (ينتهي 2027-06-30).
> 3. فيلا مودرن بالياسمين، 400م، 2,350,000 ريال، ترخيص 7200433019 (ينتهي 2027-05-01).
> 
> هل تفضل أحدها لمعاينته؟

### budget-02

- no reply contains any of [سنوي, بالسنة, سنة]

> **العميل:** ابي شقة إيجار بالملقا بالشهر 5 آلاف
>
> _tools: search_listings, save_lead_
>
> **الوكيل:** ما عندنا شقق بالملقا حالياً، بس عندنا قريب منه بالقيروان:
> 1. شقة غرفتين بالقيروان، 120م، بسعر 48,000 ريال سنشري، ترخيص 7200429955 (ينتهي 2027-01-18).
> 
> هل يناسبك هالعقار؟

