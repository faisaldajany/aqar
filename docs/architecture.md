# How the backend is built

Five rules. Each one is checked by a test (`ArchitectureTest`, `OnePlaceTest`, `OpsGateTest`, `AgentToolboxTest`), so breaking one fails the build.

## 1. Packages depend in one direction

A package uses only the ones below it.

| Layer | Packages |
|---|---|
| 9 | `affiliate` marketers who bring offices |
| 8 | `admin` the Hidaa team's console |
| 7 | `agent` the AI agent, `insights` numbers, `settings` the office's own, `ops` scheduled jobs |
| 6 | `customers` who they are and writing to them, `booking`, `report` |
| 5 | `listing`, `rental`, `calls`, `support`, `dev` |
| 4 | `whatsapp`, `auth` |
| 3 | `billing`, `privacy` |
| 2 | `office`, `common` |
| 1 | `conversation` the chats themselves, `llm` the model, `tenant` which office is asking, `config` |

When a lower package has to tell a higher one something, the lower one declares an interface and the higher one implements it:

- `billing.Referrals`: an invoice was paid or refunded. `affiliate` works out the marketer's share.
- `conversation.IncomingText`: a customer wrote. `booking` reads a rating in it, `customers` and `report` read «إيقاف».

To react to a new message, write a component that implements `IncomingText`. Nothing else changes.

## 2. A controller names an address and hands over

`XController` has the addresses and what comes from the request. The class it calls does the work and knows nothing about the web.
A controller runs no SQL. A service takes no request and builds no response.

Everything under `/api/ops` is closed by `OpsGate` before any code runs, so a new page there is private from the start.

## 3. A word with rules is a type

`SubscriptionStatus`, `Cycle`, `Invoice.Kind`, `Invoice.Status`, `Purpose`, `PriceType`, `ListingStatus`, `Stage`, `Payment`,
`Temperature`, `BookingStatus`, `VisitMode`, `EntryMethod`, `Sender`, `Outcome`, `Role`, `FalStatus`, `HandoffStatus`, `ListingSource`,
`Verdict`, `TemplateStatus`. The rule lives on the type: `cycle.months`, `plan.perMonth(cycle)`,
`stage.atLeast(…)`, `invoice.payable()`. The database keeps the name (`Stored`).

Meta may add words of its own for a template, so what it says is kept as it is; `TemplateStatus` has the ones that change what we do.

## 4. One home for each rule

| To | Use |
|---|---|
| Send a message Hidaa starts | `WhatsAppSender` |
| Run a job for every office | `Offices.each` |
| Know the date or time in Riyadh | `Riyadh` |
| Check or write a Saudi mobile, or a FAL licence | `SaudiNumbers` |
| Write an amount in riyals | `Money` |
| Know whether customers may see a listing | `Listing.available()` |
| Find the customers a listing fits | `Matching`, through `WaitingCustomers` and `ListingMatches` |
| Give the browser a file | `Download` |
| Record what the Hidaa team did | `OpsAudit` |

## 5. A class does one job, in at most 350 lines

When one grows past that, find what in it changes for a different reason and give that a class of its own.

To add to the agent:

| To | Write |
|---|---|
| Something new the agent can do | a component that implements `AgentTool`, and its description in `AgentTools` |
| An answer that must come before the AI | a component that implements `BeforeTheAgent`, with its place in `@Order` |
