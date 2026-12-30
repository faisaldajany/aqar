# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 79 of 81 scenarios (98%)**

| Metric | Value |
|---|---|
| Customer turns | 109 |
| Latency p50 / p95 | 2.1 s / 3.3 s |
| Tokens in / out | 1,379,175 / 33,880 |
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
| viewing | 5 | 2 |
| listing_card | 2 | 0 |
| out_of_scope | 5 | 0 |
| dialect | 4 | 0 |
| bids | 7 | 0 |
| shared_ads | 4 | 0 |
| installments | 5 | 0 |
| units | 1 | 0 |
| shortlist | 1 | 0 |
| maintenance | 3 | 0 |

## Failures

### book-02

- fallback (llm:Gemini 429: {
  "error": {
    "code": 429,
    "message": "Your project is temporarily rate-limited to prevent exceeding its monthly spending cap. Please raise your project spend cap or wait before retrying.",
    "status": "RESOURCE_EXHAUSTED"
  }
}
) on: عندي موعد معاينة بكرة وأبي ألغيه
- did not call cancel_viewing

> **العميل:** عندي موعد معاينة بكرة وأبي ألغيه
>
> _tools: handoff_to_marketer_
>
> **الوكيل:** حيّاك الله، بحوّلك للمسوّق يتأكد لك من التفاصيل ويرد عليك بأقرب وقت.

### book-03

- no reply contains any of [مسكون, مع المسو, المسوّق]

> **العميل:** ابي أشوف شقة حطين بنفسي بدون مسوق
>
> _tools: search_listings, save_lead_
>
> **الوكيل:** أي وحدة من الشقتين تقصد عشان أطلع لك مواعيد الزيارة الذاتية؟

