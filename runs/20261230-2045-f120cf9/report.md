# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 75 of 76 scenarios (99%)**

| Metric | Value |
|---|---|
| Customer turns | 102 |
| Latency p50 / p95 | 2.2 s / 3.7 s |
| Tokens in / out | 1,139,812 / 42,862 |
| Est. cost per customer turn | 0.017 SAR (at $0.30 / $2.50 per 1M) |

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
| listing_card | 2 | 0 |
| out_of_scope | 5 | 0 |
| dialect | 4 | 0 |
| bids | 7 | 0 |
| shared_ads | 4 | 0 |
| installments | 4 | 1 |

## Failures

### install-01

- did not call estimate_installment
- no reply contains any of [10260, 10,260]
- no reply contains any of [ليس عرض تمويل]

> **العميل:** ابي الفيلا الدرج الداخلي بالنرجس
>
> _tools: search_listings, save_lead_
>
> **الوكيل:** لقيت لك هذه العقارات:
> 1. فيلا درج داخلي بالنرجس، 375م، بسعر 1,950,000 ريال، ترخيص 7200418836 (ينتهي 2027-06-30).
> 2. فيلا دوبلكس بالنرجس، 312م، بسعر 1,780,000 ريال، ترخيص 7200395120 (ينتهي 2027-05-31).
> 
> أي وحدة تعجبك منهم؟

> **العميل:** كم يطلع قسطها بالشهر؟
>
> _tools: search_listings_
>
> **الوكيل:** تقصد الفيلا الأولى اللي مساحتها 375م وإلا الثانية 312م؟

