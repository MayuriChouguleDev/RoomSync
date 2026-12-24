# Tenant vacancies

1. Register, verify your email if prompted and save your profile. Choose one or more intentions. The first selection is also stored as the legacy primary intention.
2. In **Find a room**, choose **Post vacancy**. Choose **I live here** for an existing tenant or **I own this home** for an owner. The label is self-declared. Both use a regular member account.
3. Enter approximate neighbourhood, per-person costs, availability, occupancy, rules and preferences. Choose included or extra cost for each facility. Do not include private addresses or phone numbers. Choose up to eight photos and order them before submission. Uploading a new set replaces the whole gallery.
4. An administrator opens **Listing review**, checks the text and every photo, and approves or rejects with an audit reason. Edits require fresh review. Approval is a publication decision only.
5. Search by city, area, maximum rent, facility or listing source. The budget comparison includes maintenance. Lifestyle details compare only explicit non-flexible answers. Use **Contact flatmate** to send a request. The recipient accepts in **Messages** before either party can send chat messages.
6. In **My listings**, open **Manage** to edit, pause, reopen, mark filled or delete. Deletion hides the record and all photos. The database retains records for recovery. Free members have one active vacancy.

## API

All routes below start with /api. Sign in with a session cookie. Use the csrf value from /me as X-CSRF-Token on writes. Send JSON except for the gallery.

- PUT /profile accepts intentions as an array containing Find a room, Have a spare room or Find a flatmate.
- GET /rooms supports q, area, maxRent, facility, listedBy, mine and offset. Pages contain up to 250 listings. Owners also see their nonpublic records. The Find rooms tab displays approved, active records.
- POST /rooms and PUT /rooms/{id} accept title, description, area, city, type, listedBy (TENANT or OWNER), rent, deposit, maintenance, furnishing, available (YYYY-MM-DD), occupants, vacancies, houseRules, facilities and paidFacilities arrays, sleep, clean, smoke and pet. Send the full listing for edits.
- PUT /rooms/{id}/state accepts state OPEN, PAUSED or FILLED. DELETE /rooms/{id} hides a listing.
- POST /rooms/{id}/photo takes repeated multipart photo fields (JPEG or PNG up to 2,000,000 bytes each). GET with zero-based position reads a JPEG. DELETE clears the gallery.
- POST /admin/rooms/{id}/review requires admin, state APPROVED or REJECTED and note.
- POST /connections/{userId}, then POST /connections/{connectionId}/respond with accept. GET /messages/{connectionId} returns chronological messages, default 50 and maximum 100. Pass before equal to the oldest received id for the previous page. POST to the same path with body to send.

## Owner and moderation updates

An authorized member opening another user's listing records an aggregate detail open. Repeat opens count. This metric is for relative interest and may be inflated. Only the listing account receives the count in the ordinary listing feed. Use My listings to inspect capacity and availability and Messages to manage connection requests. This is an integrated owner workflow. No proof of ownership is implied.

Listing review flags another active listing with the same city, neighbourhood, rent and case-insensitive title. The flag is a manual review cue. It cannot establish fraud. Profile content review is a separate member request. Administrators record a decision and reason. Editing the profile clears previous approval.

## Meeting a prospective flatmate

Choose a neighbourhood on the map or enter coordinates manually. Keep door numbers out of text and photos. Review compatibility in Messages. Connected seekers can propose a video tour or in-person slot from the room. Use Visits to respond or change time. Hosts can separately share or revoke the address. Editing a listing, replacing photos or changing availability clears address disclosures.
