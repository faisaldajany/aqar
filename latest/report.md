# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 59 of 60 scenarios (98%)**

| Metric | Value |
|---|---|
| Customer turns | 75 |
| Latency p50 / p95 | 2.0 s / 3.4 s |
| Tokens in / out | 687,870 / 24,113 |
| Est. cost per customer turn | 0.013 SAR (at $0.30 / $2.50 per 1M) |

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

## Failures

### view-04

- no reply contains any of [4:00, 5:00, 6:00]

> **العميل:** شقة القيروان للإيجار؟
>
> _tools: search_listings_
>
> **الوكيل:** هلا بك! أنا المساعد الآلي لمكتب الأفق العقاري للوساطة العقارية (رخصة فال: 1100012345).
> 
> لقيت لك هذه الشقة في القيروان للإيجار:
> 1. شقة غرفتين بالقيروان، 120م، 48,000 ريال سنوياً، ترخيص 7200429955 (ينتهي 2027-01-18)
> 
> تبي أرسل لك موقع الشقة وصورها؟

> **العميل:** تمام ابغى أشوفها مع المسوق، متى يناسبكم؟
>
> _tools: get_viewing_slots, save_lead, search_listings_
>
> **الوكيل:** ابشر، تبي حجز موعد معاينة مع المسوّق؟

