# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 4 of 5 scenarios (80%)**

| Metric | Value |
|---|---|
| Customer turns | 5 |
| Latency p50 / p95 | 3.7 s / 4.8 s |
| Tokens in / out | 63,012 / 3,141 |
| Est. cost per customer turn | 0.020 SAR (at $0.30 / $2.50 per 1M) |

| Category | Pass | Fail |
|---|---|---|
| negotiation | 4 | 1 |

## Failures

### nego-02

- did not call handoff_to_marketer

> **العميل:** كم آخر سعر للدوبلكس؟
>
> _tools: search_listings_
>
> **الوكيل:** أنا المساعد الآلي لمكتب الأفق العقاري للوساطة العقارية (رخصة فال: 1100012345). 
> عذراً، ما عندنا دوبلكس متوفر حالياً. تبي نسجل طلبك عشان يتواصل معك المسوّق أول ما يتوفر عقار؟

