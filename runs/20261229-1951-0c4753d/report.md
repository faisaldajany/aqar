# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 58 of 60 scenarios (97%)**

| Metric | Value |
|---|---|
| Customer turns | 75 |
| Latency p50 / p95 | 2.0 s / 3.2 s |
| Tokens in / out | 654,532 / 23,402 |
| Est. cost per customer turn | 0.013 SAR (at $0.30 / $2.50 per 1M) |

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

## Failures

### view-01

- did not call search_listings

> **العميل:** ابي فيلا بالنرجس
>
> **الوكيل:** أهلاً بك، أنا المساعد الآلي لمكتب الأفق العقاري للوساطة العقارية (رخصة فال: 1100012345). 
> حياك الله، أبشر نبحث لك عن فيلا في حي النرجس.
> 
> يزن، هل تبحث عن فيلا للبيع أو للإيجار؟

> **العميل:** الأولى حلوة، ابي أشوفها بكرة العصر مع المسوق
>
> _tools: get_viewing_slots_
>
> **الوكيل:** عذراً، المعاينة غير متاحة لهذا الموعد. وش رايك نحدد موعد ثاني؟

### view-03

- did not call get_viewing_slots

> **العميل:** ابي أعاين شقة حطين مع المسوق
>
> _tools: search_listings, save_lead_
>
> **الوكيل:** 1. شقة تمليك 4 غرف بحطين، 205م، 1,120,000 ريال، ترخيص 7200411630 (ينتهي 2027-04-09).
> 
> العقار مسكون، وتفضّل معاينة مع المسوّق. هل يناسبك؟

