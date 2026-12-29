# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 66 of 67 scenarios (99%)**

| Metric | Value |
|---|---|
| Customer turns | 88 |
| Latency p50 / p95 | 2.2 s / 3.8 s |
| Tokens in / out | 967,007 / 29,602 |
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
| negotiation | 4 | 1 |
| human | 3 | 0 |
| viewing | 7 | 0 |
| listing_card | 2 | 0 |
| out_of_scope | 5 | 0 |
| dialect | 4 | 0 |
| bids | 7 | 0 |

## Failures

### nego-02

- did not call handoff_to_marketer

> **العميل:** كم آخر سعر للدوبلكس؟
>
> **الوكيل:** هلا بك، أنا المساعد الآلي لمكتب الأفق العقاري للوساطة العقارية (رخصة فال: 1100012345). 
> 
> عشان أفيدك بدقة، وش الدوبلكس اللي تقصده أو وش رقم ترخيصه؟

