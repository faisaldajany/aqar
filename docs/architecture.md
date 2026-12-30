# How the backend is built

Five rules. Each one is checked by a test (`ArchitectureTest`, `OnePlaceTest`, `OpsGateTest`, `AgentToolboxTest`), so breaking one fails the build.

## 1. Packages depend in one direction

A package uses only the ones below it.

| Layer | Packages |
|---|---|
| 9 | `affiliate` marketers who bring offices |
| 8 | `admin` the Hidaa team's console |
| 7 | `agent` the AI agent, `insights` numbers, `settings` the office's own, `ops` scheduled jobs, `partners` offices working together |
| 6 | `customers` who they are and writing to them, `booking`, `report` |
| 5 | `listing`, `rental`, `calls`, `support`, `dev` |
| 4 | `whatsapp`, `auth` |
| 3 | `billing`, `privacy` |
| 2 | `office`, `common` |
| 1 | `conversation` the chats themselves, `llm` the model, `tenant` which office is asking, `text` how words are written, `config` |

When a lower package has to tell a higher one something, the lower one declares an interface and the higher one implements it:

- `billing.Referrals`: an invoice was paid or refunded. `affiliate` works out the marketer's share.
- `conversation.IncomingText`: a customer wrote. `booking` reads a rating in it, `customers` and `report` read «إيقاف».
- `conversation.Staff`: whose number is the office's own. `listing` answers from the marketers with the assistant.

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

## The marketer's assistant

A message from a marketer who has the assistant turned on is work, not a customer. `conversation.Staff` says whose number
it is, the chat is stored with origin `STAFF`, and `agent/MarketerAssistant` answers it before anything else, so it uses
none of the plan's conversations.

To add something it can do: write a component implementing `AssistantTool`, and describe it to the model in
`AssistantTools.specs` (a test checks that the two match). If it changes something, add its name to `CHANGES`: a reply that
says it was done without one of these having succeeded is sent back to the model. While a tool runs the database shows only
that marketer's viewings and customers. What a marketer may do to a listing is decided in `listing/MarketerListings`.

`AssistantEval` plays its scenarios on the real model: run the "Agent eval" workflow with `only` = `assistant`.

## Where a chat began

`conversations.origin` is `CHAT` (a customer who wrote), `IMPORT` (from the office's old list, not written yet) or `STAFF`.
Anything that counts customers counts `CHAT` only. `contacts.may_write` is false for an imported customer who has not agreed
to messages; `Matching.Candidate.mayWrite` carries it, and nothing Hidaa starts is sent to them.

## What crosses between offices

Only `shared_listings` (what an ad shows of a listing its office chose to share, kept true by a trigger) and
`partner_requests` (its policy shows a row to the two offices in it). Neither has a column for a customer.
