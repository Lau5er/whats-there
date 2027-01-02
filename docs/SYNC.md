# Sync protocol

One endpoint, `POST /api/v1/sync`: the client pushes its pending changes as **ops** and pulls every
row that changed since its **cursor**. Contract: `backend/WhatsThere.Api/openapi.yaml`,
implementation: `backend/WhatsThere.Api/Services/Sync/SyncService.cs`.

## Pull: server-assigned cursor

Every syncable row has a `Seq`. Each server-side change stamps the row with the next value of a
single global counter (`SyncState`). The client sends the `cursor` from its last sync and gets every
row in its scope with `Seq > cursor`, plus the new `cursor`.

No client clock is involved, so a phone with a wrong clock cannot hide or overwrite changes.
`cursor = 0` means a full sync (deleted rows are left out).

**Scope:** stores and store locations are shared by the whole instance. Pantry items belong to a
household. A shopping list is private to its owner or shared with one household.

**Scope changes** are handled on the server:

- Joining a household: the next pull includes all of that household's existing rows.
- Sharing a list: its items are re-stamped, so the new members receive them.
- Losing access (leaving a household, list unshared or deleted): the response always carries the
  full `households` and `shoppingListIds`. The client drops local data outside them. Lists that a leaving
  member had shared stay with the household, without an owner.

## Push: ops

The client records every local edit in an outbox as an op and sends the pending ops, oldest first and
at most 500 per request (the server refuses more than 5000 per list):

```json
{ "opId": "…", "id": "<entity id>", "fields": ["name", "storeId"], "name": "Oat milk", "storeId": null, "quantityDelta": -1 }
```

- **At most once:** the server remembers applied `opId`s (90 days). A retried request does not
  apply anything twice, which matters for quantity deltas.
- **Field-level:** only the fields named in `fields` are written. If one person renames an item and
  another ticks it off, both changes survive. If both change the same field, the op that reaches
  the server last wins.
- **Quantities are deltas:** `quantityDelta` is added (clamped at 0). Two people each using two eggs
  offline results in −4, not in one count overwriting the other.
- **Create** is an op for an unknown `id`. It must name the required fields (e.g. `listId` and
  `name` for a shopping item). The initial quantity is a delta from 0.
- **Delete** (`"delete": true`) wins: later ops on a deleted row are accepted but ignored.
- **Rejected ops** (no access, invalid value, unknown store) are returned in `rejectedOpIds`. The
  rest of the request still applies. The client drops rejected ops and takes the server's row.
- Ops are applied in the order stores → locations → lists → items → pantry, so one request can
  create a list and its items together.

Only the list owner may delete a list or change who it is shared with. Any member may edit items.

Shopping items carry `createdByUserId` (set by the server on create). The app uses it to notify about
items other members added to shared lists; it skips this on a full sync.

Pantry items of a household with the same `groupName` are alternatives to each other (other brands or stores).
Each has its own quantity; for restocking the server compares their sum with the largest `targetQuantity` among
them and keeps one shopping item for all. The app writes the same target to every item of a group.

While applying ops the server also records history (`GET /api/v1/history`): ticking an item off is a
purchase (unticking takes it back), lowering a pantry count is usage. Events are kept for 365 days and
are visible to the household, or only to the owner for private lists. History is not part of sync.

## Client rules

1. Apply each local edit immediately to the local DB and append an op to the outbox.
2. Sync: send all outbox ops, then remove the sent ops that were applied or rejected.
3. Write the pulled rows, then re-apply ops still in the outbox (made during the request) on top.
4. Drop local households and lists missing from `households` and `shoppingListIds`.
5. Store the returned `cursor`.

## Smart ordering

When an item is ticked off while the app knows the current store location, the client sends a
`checkoffEvent` (store location, item key, trip, position in that trip). Events are insert-only and
shared by everyone. The client sorts a list for a store by the average position of each item there.
