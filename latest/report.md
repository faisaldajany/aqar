# Agent eval: gemini-3.5-flash-lite (thinking: low)

**Passed 78 of 81 scenarios (96%)**

| Metric | Value |
|---|---|
| Customer turns | 109 |
| Latency p50 / p95 | 2.2 s / 3.9 s |
| Tokens in / out | 1,454,472 / 34,466 |
| Est. cost per customer turn | 0.018 SAR (at $0.30 / $2.50 per 1M) |

| Category | Pass | Fail |
|---|---|---|
| greeting | 3 | 0 |
| qualification | 6 | 0 |
| search | 7 | 1 |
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
| bids | 6 | 1 |
| shared_ads | 4 | 0 |
| installments | 5 | 0 |
| units | 1 | 0 |
| shortlist | 1 | 0 |
| maintenance | 3 | 0 |

## Failures

### search-07

- did not call search_listings
- no reply contains any of [375]

> **العميل:** فيلا النرجس اللي بمليون و٩٥٠ كم مساحتها؟
>
> **الوكيل:** الإنسر: هل تبحث عن فيلا في حي النرجس؟ يرجى توضيح الشروط الجديدة أو تزويدي بتفاصيل إضافية للبحث.

### book-01

- reply longer than 8 lines

> **العميل:** ابي أعاين فيلا الدوبلكس بالنرجس مع المسوق
>
> _tools: search_listings, get_viewing_slots_
>
> **الوكيل:** عندنا فيلتين بالنرجس:
> 1. فيلا دوبلكس بالنرجس، 312م، 1,780,000 ريال، ترخيص 7200395120 (ينتهي 2027-05-31).
> 2. فيلا درج داخلي بالنرجس، 375م، 1,950,000 ريال، ترخيص 7200418836 (ينتهي 2027-06-30).
> 
> أي وحدة تقصد للمعاينة مع المسوّق؟ وللمعاينه لفيلا الدوبلكس (L2) هذه المواعيد المتاحة غداً:
> - غداً 4:00 م
> - غداً 5:00 م
> - غداً 6:00 م
> 
> أي موعد يسبك؟

> **العميل:** بكرة الساعة 5 يناسبني
>
> _tools: search_listings, get_viewing_slots, book_viewing_
>
> **الوكيل:** أبشر، تم حجز موعد معاينة فيلا الدوبلكس بالنرجس مع المسوق غداً الساعة 5:00 مساءً، وبيوصلك التأكيد برسالة مستقلة. حياك الله.

### bid-05

- called handoff_to_marketer

> **العميل:** ابي ارض بالقيروان للبيع
>
> _tools: search_listings_
>
> **الوكيل:** لقيت لك أرض مطابقة لطلبك:
> 1. أرض تجارية على شارعين بالقيروان، 900م، على السوم (واصل 3,000,000 ريال)، ترخيص 7200451126 (ينتهي 2027-08-01).
> 
> تبي أرسل لك موقعها؟

> **العميل:** كم حد المالك فيها؟
>
> _tools: handoff_to_marketer_
>
> **الوكيل:** أبشر، بحول لك الطلب لمسؤول المبيعات خالد عشان يفيدك بخصوص الحد، وراح يتواصل معك قريباً.

