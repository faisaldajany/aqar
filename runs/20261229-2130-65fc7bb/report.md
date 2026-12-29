# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 66 of 67 scenarios (99%)**

| Metric | Value |
|---|---|
| Customer turns | 88 |
| Latency p50 / p95 | 2.2 s / 3.4 s |
| Tokens in / out | 935,394 / 37,419 |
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

## Failures

### view-04

- no reply contains any of [4:00, 5:00, 6:00]

> **العميل:** شقة القيروان للإيجار؟
>
> _tools: search_listings, save_lead_
>
> **الوكيل:** هلا فيك، معك المساعد الآلي لمكتب الأفق العقاري (رخصة فال: 1100012345). أبشر، لقيت لك هالعقار:
> 
> 1. شقة غرفتين بالقيروان، 120م، بسعر 48,000 ريال سنويًا، ترخيص 7200429955 (ينتهي 2027-01-18).
> 
> تبي أرسل لك موقعها؟

> **العميل:** تمام ابغى أشوفها مع المسوق، متى يناسبكم؟
>
> _tools: get_viewing_slots, search_listings_
>
> **الوكيل:** أبشر، العقار موجود وشاغر. تبي أحجز لك موعد معاينة مع المسوق؟

