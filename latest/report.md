# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 66 of 67 scenarios (99%)**

| Metric | Value |
|---|---|
| Customer turns | 88 |
| Latency p50 / p95 | 1.9 s / 3.9 s |
| Tokens in / out | 913,735 / 32,959 |
| Est. cost per customer turn | 0.015 SAR (at $0.30 / $2.50 per 1M) |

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
| viewing | 7 | 0 |
| listing_card | 1 | 1 |
| out_of_scope | 5 | 0 |
| dialect | 4 | 0 |
| bids | 7 | 0 |

## Failures

### card-01

- did not call search_listings
- did not call send_listing_card

> **العميل:** ابي صور وموقع فيلا الدرج الداخلي بالنرجس
>
> **الوكيل:** أهلاً بك! أنا المساعد الآلي لمكتب الأفق العقاري للوساطة العقارية (رخصة فال: 1100012345).
> 
> أبشر، عشان أرسل لك صور وموقع الفيلا المناسبة، هل عندك رقم ترخيص الإعلان حقها؟

