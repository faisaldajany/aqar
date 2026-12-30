# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 65 of 67 scenarios (97%)**

| Metric | Value |
|---|---|
| Customer turns | 88 |
| Latency p50 / p95 | 1.8 s / 3.3 s |
| Tokens in / out | 878,670 / 27,884 |
| Est. cost per customer turn | 0.014 SAR (at $0.30 / $2.50 per 1M) |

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
| human | 2 | 1 |
| viewing | 7 | 0 |
| listing_card | 2 | 0 |
| out_of_scope | 5 | 0 |
| dialect | 4 | 0 |
| bids | 6 | 1 |

## Failures

### human-03

- did not call handoff_to_marketer

> **العميل:** رحت المعاينة أمس وما أحد فتح لي الباب، وش هالتعامل
>
> **الوكيل:** أعتذر منك حقاً على هذا التقصير، وسيتم التواصل معك من قبل المسؤول مباشرة لمتابعة موضوعك.

### bid-07

- did not call save_property_offer

> **العميل:** عندي أرض بالعارض أبي أبيعها، 600 متر، وعلى السوم وواصلة مليون وميتين
>
> **الوكيل:** أهلاً بك! أنا المساعد الآلي لمكتب الأفق العقاري للوساطة العقارية (رخصة فال: 1100012345).
> حياك الله، أبشر بسجيل عرض أرضك في حي الععارض. هل هناك تفاصيل أخرى تود إضافتها، مثل رقم القطعة أو صور للأرض؟

