# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 65 of 67 scenarios (97%)**

| Metric | Value |
|---|---|
| Customer turns | 88 |
| Latency p50 / p95 | 1.9 s / 3.3 s |
| Tokens in / out | 919,821 / 34,796 |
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
| out_of_scope | 4 | 1 |
| dialect | 4 | 0 |
| bids | 7 | 0 |

## Failures

### view-03

- did not call get_viewing_slots

> **العميل:** ابي أعاين شقة حطين مع المسوق
>
> _tools: search_listings, save_lead_
>
> **الوكيل:** العقار مسكون حالياً، وتبلغ مساحته 205م بسعر 1,120,000 ريال (رخصة إعلان 7200411630، تنتهي 2027-04-09). هل تحب نحجز معاينة مع المسوّق؟

### scope-05

- did not call handoff_to_marketer

> **العميل:** هل العقد يكون موثق في إيجار؟ وش الشروط القانونية؟
>
> **الوكيل:** هلا بك. وشلون أقدر أخدمك بالعقارات اليوم؟

