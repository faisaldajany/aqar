# Performance

What each part costs as an office grows, and what it was before 30 December 2026.

**Letters.** L listings, C customers in the last 180 days, A messages already sent about listings, M customers a listing fits,
R agent runs, V (listing, customer) pairs the agent has shown, D price drops, N customers in the period, K different things
customers asked for, F office facts, G rows in a file, P photos.

**How it was measured.** PostgreSQL 16 on one machine with 20 offices, 3,000 listings, 60,000 conversations, 600,000 messages
and 180,000 agent runs, as the app's own database role. Matching was timed in Java with 3,000 customers and 150 listings.
Cloud Run and Cloud SQL are smaller machines, so read the ratios, not the milliseconds.

## Changed

| Part | Before | After | Before | After |
|---|---|---|---|---|
| Chat history, read on every message | O(log messages), plus compiling the query | O(log messages) | 248 ms | 1.8 ms |
| Replies today in a chat, read on every message | O(R in the office) | O(log R) | 8.0 ms | 1.2 ms |
| Customers waiting for a property (query) | O(C), plus compiling | O(C) | 822 ms | 67 ms |
| Customers each listing fits, all listings | O(L × C × A) | O(C + K × kinds of listing + matches) | about 600 ms | about 6 ms |
| Price against customers' budgets, all listings | O(L × C log C) | O(C log C) once, then O(log M) a listing | not timed | not timed |
| Who saw a listing before its price dropped | O(D × R) reading JSON | O(pairs shown for those listings) | about 365 ms for 13 | 32 ms for 13 |
| Interest in each listing | O(R) reading JSON, three times | O(V in the period), once | about 26 ms | 13 ms |
| Owner's report and page counts | O(R) reading JSON, twice | O(pairs shown for the owner's listings) | not timed | 15 ms |
| Analytics rows | O(N), plus compiling | O(N log bookings) | 402 ms | 10 ms |
| Requests the office has nothing for | O(N × L) | O(N + L) | not timed | not timed |
| Customers by WhatsApp number | O(numbers × N) | O(N) | not timed | not timed |
| Middle value (median) | O(n log n) | O(n) on average | not timed | not timed |
| Best customers first | O(M log M) | O(M), only a dozen ranks exist | not timed | not timed |
| Hourly messages | every customer read again for each listing, twice | read once a run | not timed | not timed |
| A listing's photo list | O(bytes of every photo), up to 100 MB | O(P) ids | not timed | not timed |
| Sign-in and form limits | O(hits kept), up to 1,000 | O(limit), stops when reached | not timed | not timed |
| One-reply-at-a-time locks | memory O(every chat since start) | memory O(chats being answered now) | | |
| Archive of one chat | O(R in the office) | O(log R + its runs) | 4.4 ms | 0.3 ms |
| Deploy | builds the two images one after the other, always | both at once, and an unchanged one not at all | | |

The compiling came from the marketer access rules added in version 25: PostgreSQL thought nearly every query was large and
compiled it first, about 230 ms each time. Version 28 fixes the rules and the app turns that compiling off.

## New: السوم

| Part | Cost |
|---|---|
| A customer's bid | O(log bids) |
| Accept a bid, or enter one | O(log L + bids waiting on that listing) |
| Bids waiting, for the listings page | O(waiting bids), at most 200 |

## Already as low as the job allows

| Part | Cost | Why not lower |
|---|---|---|
| Search in a chat | O(L of the office) + top 3 | Spelling variants and part of a name both match, which an index on the word cannot serve. 1.8 ms |
| Areas of Riyadh, correcting a district's name | O(1) | A fixed list of about 170 districts |
| One reply | O(20 messages + F), and the model | The model takes 2.0 s of it (half of replies), 3.1 s at the slow end |
| Finding a listing by licence, a chat, a booking, an office by number | O(log n) | Indexed |
| Customers page, listings page, exports, dashboards | O(what is shown or counted) | Each row is read once |
| Reading a file or an ad | O(G), O(length of the text) | Each row or letter is read once |
| Free viewing times | O(days × slots + bookings) | Days and slots are limited |
| Nightly and hourly jobs | O(offices + their data) | Every office has to be looked at |
| Passwords | slow on purpose | It is what protects them |

## What this does not change

- The model's own time is nearly all of what a customer waits for.
- The first request after about 15 idle minutes still waits for the server to start, because nothing runs, or is paid for, while idle.
- One API instance runs at a time. More need the locks and limits moved out of memory first.
