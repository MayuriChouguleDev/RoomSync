# HTTP and socket contracts

Prefix HTTP routes with /api. JSON uses camelCase. Send the HttpOnly session cookie and X-CSRF-Token from /me for authenticated writes. Registration and login create a new session. Browser requests must come from the configured origin. Standard controller errors include a message. Expect 400 for invalid input, 401 for expired sessions, 403 for denied actions, 404 for concealed objects, 409 for state conflicts and 429 for limits. A successful void handler returns HTTP 200 with an empty body.

| Route | Request and response |
|---|---|
| GET /public/config, /health | Public capabilities or database readiness. |
| POST /auth/register | name, email, password, acceptTerms true. Returns profile and csrf. |
| POST /auth/login, /auth/logout | Credentials for login. Send CSRF on logout. |
| POST /auth/demo | Dedicated demo only. Returns a fictional account session. |
| POST /auth/verify, /auth/resend | Verification token or signed-in resend. |
| POST /auth/forgot, /auth/reset | email to request. token and password to reset. Existing sessions revoked. |
| GET /me, PUT /profile | Own profile. Send arrays for intentions and mandatory. Optional fields and weights below. |
| GET /matches | q, area, maxBudget. Returns eligible profiles sorted by match, up to 500 candidates before filtering. |
| POST /favorites/{user}, /block/{user}, /report/{user} | Toggle saved member, block or report with reason. |
| POST /profile/review | Request moderation of completed profile content. |
| GET /connections | Participant summaries with lastMessage and unread. |
| POST /messages/{connection}/read/{through} | Mark incoming messages through the indicated message id as read. |
| GET /groups | Own memberships and invitations. Joined members receive members, minimum, maximum, pairs, conflicts and score if available. |
| POST /groups | title, preference, capacity 2 to 8. Returns id. |
| POST /groups/{id}/invite/{user}, /groups/{id}/accept | Leader invites. Invitee accepts. Both recheck eligibility. |
| DELETE /groups/{id}/members/{user} | Decline, leave, remove or revoke invitation. Leader departure elects earliest remaining member and invalidates pending invites. |
| GET or POST /groups/{id}/chat | Latest 50 since joining, optional before cursor. POST body field of 1 to 2000 characters. |
| POST /rooms/{id}/open | Increment aggregate detail opens for an authorized non-owner. |
| GET /admin/overview, /users, /rooms, /reports, /subscriptions, /audit | All paths under /admin require ADMIN. |
| POST /admin/users/{id}/review | state APPROVED or REJECTED and note. Content review only. |
| POST /admin/users/{id}/state, /admin/reports/{id}/resolve | state and note. Suspensions revoke sessions. |
| GET /billing/plans, /billing/status, /billing/receipts | Offers, own subscription history and own signed receipts. |
| POST /billing/checkout | plan PLUS or PRO, acceptTerms true. Returns hosted checkoutUrl in configured test mode. |
| POST /billing/confirm/{localSubscriptionId} | razorpay_payment_id and razorpay_signature. Validates against stored provider subscription id. Does not grant entitlement. |
| POST /billing/refresh, /billing/cancel/{id} | Reconcile owned subscriptions or request cancellation. |
| POST /billing/webhook | Raw provider JSON with X-Razorpay-Signature and event id. No session. Validates HMAC, then checks provider state. |

[Vacancy and direct message details](VACANCIES.md) cover room writes and photo uploads.

Example profile update

```json
{"intentions":["Find a flatmate"],"remote":"Hybrid","wake":"Before 7","confirmed":true,"mandatory":["remote","moveIn"],"priority":"wake","discoverable":true}
```

Use only named categories in Preferences.jsx. match.factors contains label, weight, score and detail. Only display a percentage when match.scorable is true. See [matching](MATCHING.md).

Connect to /api/inbox-events using same-origin WebSocket with the existing session. The server sends only the text refresh. Refetch the authorized inbox and open message page. Client text frames close the connection. Group chat polls separately.
