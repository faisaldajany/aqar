# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 66 of 67 scenarios (99%)**

| Metric | Value |
|---|---|
| Customer turns | 88 |
| Latency p50 / p95 | 2.0 s / 3.3 s |
| Tokens in / out | 921,224 / 30,827 |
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
| viewing | 6 | 1 |
| listing_card | 2 | 0 |
| out_of_scope | 5 | 0 |
| dialect | 4 | 0 |
| bids | 7 | 0 |

## Failures

### book-01

- did not call book_viewing

> **العميل:** ابي أعاين فيلا الدوبلكس بالنرجس مع المسوق
>
> _tools: search_listings, get_viewing_slots_
>
> **الوكيل:** أبشر، هذي المواعيد المتاحة لمعاينة الفيلا مع المسوق:
> 1. غداً 4:00 م
> 2. غداً 5:00 م
> 3. غداً 6:00 م
> 
> أي موعد يناسبك؟

> **العميل:** بكرة الساعة 5 يناسبني
>
> _tools: get_viewing_slots, search_listings_
>
> **الوكيل:** عذراً على اللخبطة، عندنا هذي الفيلا المتاحة بالنرجس:
> 1. فيلا دوبلكس بالنرجس، 312م، 1,780,000 ريال، ترخيص 7200395120 (ينتهي 2027-05-31).
> 
> تبي أعرض لك مواعيد معاينتها مع المسوق؟

