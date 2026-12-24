# RoomSync architecture and software requirements

## Scope

Students and working adults need to find shared housing, compare household routines, form a group and communicate without exchanging contact details. A tenant can offer spare capacity without a separate owner account. A moderator reviews content. Platform-mediated property payments, identity document processing and live calls are outside this release.

| Requirement | Acceptance criterion |
|---|---|
| F1 Account | A signed-in unverified member in production can verify or resend before accessing protected resources. |
| F2 Discovery | A member sees eligible visible peers, matched answers, trade-offs and optional missing information. |
| F3 Vacancies | A tenant submits costs, rules and photos. A reviewer approves. A seeker searches and contacts the tenant. A filled listing disappears. |
| F4 Groups | A leader invites accepted connections. Joined members share budgets and group history since joining. Competing acceptances never exceed capacity. |
| F5 Trust | A member can hide from discovery, block or report peers, request profile review and see unread messages. |
| F6 Revenue | Only provider-confirmed, unexpired subscriptions affect limits. Live checkout is disabled. |
| N1 Privacy | Other members cannot read arbitrary conversations, galleries or payment receipts. Private account fields stay out of search results. |
| N2 Consistency | Membership, gallery changes and quotas use transactions and database constraints. |
| N3 Usability | Core discovery and chat work at 390 and 1440 CSS pixels in the browser test. |
| N4 Recovery | Versioned migrations run on new schemas. A disposable dump must restore into an empty database with matching counts. |

## Components

```mermaid
flowchart LR
  UI[React + Vite] -->|JSON, cookie and CSRF| Guard[RequestGuard]
  Guard --> Controllers[Spring MVC controllers]
  Controllers --> Access[DbAccess / JDBC]
  Controllers --> Match[MatchEngine]
  Controllers --> Mail[EmailService]
  Controllers --> Billing[BillingService]
  Controllers --> Photos[PhotoObjects]
  Access --> SQL[(PostgreSQL or local H2)]
  Photos --> Disk[Optional private mounted volume]
  Mail --> Out[Resend or local outbox]
  Billing --> Provider[Razorpay test only]
  Controllers --> WS[InboxSocket]
  WS -->|Refresh signal| UI
  Flyway --> SQL
```

One deployable Java application keeps transaction boundaries simple. React ships as static assets in the executable jar. The Python service is still packaged for comparison. Ranking does not depend on its availability. A session, socket registry and request counters live in one JVM. Multi-replica operation requires shared state and event distribution.

## Entity relationships

```mermaid
erDiagram
  ACCOUNTS ||--|| PROFILES : describes
  ACCOUNTS ||--o{ ROOMS : lists
  ROOMS ||--o{ ROOM_PHOTOS : orders
  ACCOUNTS ||--o{ CONNECTIONS : participates
  CONNECTIONS ||--o{ MESSAGES : contains
  ACCOUNTS ||--o{ HOUSEHOLD_MEMBERS : joins
  HOUSEHOLDS ||--o{ HOUSEHOLD_MEMBERS : includes
  HOUSEHOLDS ||--o{ HOUSEHOLD_CHAT : contains
  ACCOUNTS ||--o{ SUBSCRIPTIONS : owns
  SUBSCRIPTIONS ||--o{ PAYMENT_RECEIPTS : references
  ACCOUNTS ||--o{ ACCOUNT_TOKENS : requests
  ACCOUNTS ||--o{ MODERATION_AUDIT : records
```

See [database notes](DATABASE.md) and the SQL files for every column, index, block, report, favourite and legacy table.

## Use case and sequence

As a member looking for a shared lease, I want to know if another person fits the household and whether a place is still available before joining.

```mermaid
sequenceDiagram
 participant Lead
 participant API as GroupController
 participant DB as PostgreSQL
 participant Invitee
 Lead->>API: Invite an accepted connection
 API->>DB: Lock group and validate leader, capacity and peers
 API->>DB: Insert INVITED and commit
 Invitee->>API: Accept with session and CSRF
 API->>DB: Lock same group, recheck invitation and all constraints
 alt available
   API->>DB: Set JOINED and joined_at
   API-->>Invitee: Success
 else full
   API-->>Invitee: 409 conflict
 end
```

## Design trade-offs

Constructor injection supplies dependencies. PhotoObjects is a storage port. MatchEngine is a pure scoring policy. DbAccess adapts JDBC rows and centralizes access checks. Spring transaction proxies surround controller writes. These separate some concerns, although ApiController still mixes orchestration and SQL. Extracting typed services and DTOs is preferable to splitting into microservices today.

## Realtime boundaries

Leaflet clusters the current result set. A single Spring process owns servlet sessions, private call and location state, and inbox sockets. JDBC persists visits and missed calls. WebRTC carries media directly in local tests and requires relay candidates in production. Restart terminates calls. Before adding replicas, share revocation and session state and design authenticated cross-node routing with expirations.
