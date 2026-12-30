# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 65 of 67 scenarios (97%)**

| Metric | Value |
|---|---|
| Customer turns | 88 |
| Latency p50 / p95 | 1.9 s / 3.4 s |
| Tokens in / out | 926,193 / 32,090 |
| Est. cost per customer turn | 0.015 SAR (at $0.30 / $2.50 per 1M) |

| Category | Pass | Fail |
|---|---|---|
| greeting | 3 | 0 |
| qualification | 6 | 0 |
| search | 8 | 0 |
| no_match | 4 | 0 |
| location | 6 | 0 |
| budget | 4 | 1 |
| expired | 2 | 0 |
| negotiation | 5 | 0 |
| human | 3 | 0 |
| viewing | 6 | 1 |
| listing_card | 2 | 0 |
| out_of_scope | 5 | 0 |
| dialect | 4 | 0 |
| bids | 7 | 0 |

## Failures

### budget-01

- no reply contains any of [7200429955, 7200440187]
- no search_listings call with min_price=40000 (got [])
- no search_listings call with max_price=50000 (got [])

> **العميل:** شقة إيجار بين 40 و 50 ألف
>
> **الوكيل:** هلا فيك! أنا المساعد الآلي لمكتب «مكتب الأفق العقاري» للوساطة العقارية (رخصة فال: 1100012345). حياك الله، أبشر باللي يرضيك.
> 
> الإيجار المقصود سنوي، وصحيح؟ وأي حي أو جهة بالرياض تبي الشقة تكون فيه؟

### view-03

- did not call get_viewing_slots

> **العميل:** ابي أعاين شقة حطين مع المسوق
>
> _tools: search_listings, save_lead_
>
> **الوكيل:** العقار الحالي مسكون، وتبين معاينته مع المسوّق. هل يناسبك يوم الأحد 2027-01-03 الساعة 16:00؟

