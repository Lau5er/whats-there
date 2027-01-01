# Threat model: What's There?
<!-- threat-model-format: 1 -->
<!-- For reviewers, human or not: who attacks, what must hold, what is accepted on purpose. -->

## System
A self-hosted pantry and shopping list: an ASP.NET Core API with SQLite, an Android app and the same app in the
browser, served by the API. One server instance belongs to one family; there is no open registration. The family
runs the server itself, usually reachable from the internet through its own HTTPS reverse proxy.
Does not ship: `backend/WhatsThere.Api.Tests`, `frontend/e2e`, `docs`.

## Principals
- P1 Internet client: anyone who can reach the server. Controls: every request without a session, invite links, their source addresses. Trusted for: nothing.
- P2 Former member: left or was removed from a household, was deleted, or lost the admin role. Controls: old tokens, passwords and invite codes, possibly a modified app. Trusted for: nothing in that household any more.
- P3 Holder of something stolen: a copied token, an old password, a lost phone. Trusted for: nothing once the owner changed the password or logged out on all devices.
- P4 Member: signed in and in a household. Controls: that household's pantry, shared lists, photos and invites; all stores of the instance. Trusted for: these, and for not attacking the family.
- P5 Admin: a family member who manages the users. Trusted for: accounts and membership of every household.
- P6 Operator: runs the server and its configuration. Trusted for: everything.

## Assets
- A1 Accounts and sessions: whoever has one reads and changes the family's data.
- A2 Household data: what a family has at home, buys and when; photos; history.
- A3 The operator's secrets: JWT key, Geoapify key.
- A4 Unsynced changes on a device: lost for good if dropped.

## Wanted
- W1 P1 gets a session or an account without a valid invite or password. Where: S1, S5. Why: opens everything else.
- W2 P2 or P3 keeps or regains access after removal, password change or logging out everywhere, also through races. Where: S1, S2. Why: these are the family's only remedies.
- W3 A user reads or changes a household or private list they do not belong to. Where: S2, S3. Why: a user can be in several households, others stay private.
- W4 The app sends credentials or tokens to a server the user did not choose. Where: S5. Why: a link is enough to try.
- W5 One user's local data is shown to, or synced as, another user, or unsynced changes are lost. Where: S5, S3. Why: shared devices are normal in a family.
- W6 A3 reaches a client, a log or the repository. Where: S4, S6.
- W7 One request, or a few by P1, stop the server for everyone. Where: S1, S3.

## Not wanted
- N1 Stores, store locations and check-off events being visible to and editable by every user of the instance. Reason: shared on purpose. Source: `docs/ROADMAP.md` (Stores), `docs/SYNC.md`.
- N2 A current member (P4) annoying their own family: deleting or editing shared data, or using up a quota. Reason: members trust each other and are equal. Source: `docs/ROADMAP.md` (Households). Still wanted: W3, W5 and anything that gives them someone's account.
- N3 Strangers locking a username by typing wrong passwords. Reason: the price of stopping distributed guessing; known devices are exempt and admins can lift it. Source: `backend/WhatsThere.Api/Services/FailedLogins.cs`.
- N4 `X-Forwarded-For` being believed from private networks. Reason: the reverse proxy may run anywhere in the LAN. Source: `backend/WhatsThere.Api/Program.cs`.
- N5 Weaknesses that need the operator's own access or a configuration the README advises against. Reason: P6 is trusted.
- N6 An access token issued in the same second as a sign-out everywhere working until it expires. Reason: token times are whole seconds, and a new sign-in right after must work. Source: `backend/WhatsThere.Api/Services/Users.cs`.

## Validation
- V1 A finding names the principal, the request or action, and the code path to the result.
- V2 A finding about P4 says what they gain beyond what a member may do anyway.
- V3 Races: show the two code paths and why no lock or condition separates them.
- V4 Tests: `dotnet test --project backend/WhatsThere.Api.Tests` (attacks over HTTP: `Security/HttpSecurityTest.cs`).

## Surfaces
### S1 Sign-in and sessions
- paths: `backend/WhatsThere.Api/Controllers/AuthController.cs`, `backend/WhatsThere.Api/Controllers/AccountController.cs`, `backend/WhatsThere.Api/Services/Users.cs`, `backend/WhatsThere.Api/Services/FailedLogins.cs`, `backend/WhatsThere.Api/Services/KnownDevices.cs`, `backend/WhatsThere.Api/Services/TokenService.cs`, `backend/WhatsThere.Api/Services/ClientAddress.cs`, `backend/WhatsThere.Api/Program.cs`
- reached by: P1, P2, P3
- input: usernames, passwords, refresh tokens, device keys, invite codes
- invariants:
  - I1 Every password check counts as a failure before it starts, under the write lock. Enforced: `FailedLogins.cs` `BeginAttemptAsync`.
  - I2 A refresh token is exchanged at most once, and a copy in use ends all sessions. Enforced: `AuthController.cs` `ExchangeAsync`.
  - I3 No session, known device or open invite code from before a password change or sign-out everywhere survives it. Enforced: `Users.cs` `SignOutEverywhereAsync`, called while holding `SyncSequence.LockAsync`.
  - I4 Without a valid invite, no answer tells whether a username exists. Enforced: `AuthController.cs` `Login`, `Register`.
- sinks: issuing tokens, creating users

### S2 Households, invites and administration
- paths: `backend/WhatsThere.Api/Controllers/HouseholdsController.cs`, `backend/WhatsThere.Api/Controllers/AdminController.cs`, `backend/WhatsThere.Api/Controllers/InvitePageController.cs`, `backend/WhatsThere.Api/Services/Invites.cs`, `backend/WhatsThere.Api/Services/Access.cs`
- reached by: P1 (invite page), P2, P4, P5
- input: household and user ids, invite codes, names
- invariants:
  - I5 An invite works once, until it expires, and only while its creator is a member of the household or an admin. Enforced: `Invites.cs` `RedeemAsync`.
  - I6 Whoever leaves a household keeps no access to its lists, not even as their former owner. Enforced: `HouseholdsController.cs` `RemoveMember`.
  - I7 Admin rights are read from the database on every request, not from the token. Enforced: `Access.cs` `IsAdminAsync`.
  - I19 Only panels get the firmware file. Enforced: `PanelController.cs` `Firmware`.
  - I18 A pantry panel is never an admin, not even as the first user of a fresh server: its password can be read from the device. Enforced: `AuthController.cs` `Register`, `AdminController.cs` `SetAdmin`.
- sinks: membership, admin role

### S3 Sync and photos
- paths: `backend/WhatsThere.Api/Controllers/SyncController.cs`, `backend/WhatsThere.Api/Controllers/PhotosController.cs`, `backend/WhatsThere.Api/Services/Sync/**`, `backend/WhatsThere.Api/openapi.yaml`
- reached by: P2, P4
- input: ops with arbitrary ids and fields, check-off events, image bytes
- invariants:
  - I8 An op changes only what its sender may access, checked on the stored row and on the new parent. Enforced: `SyncService.cs` `ApplyAsync`, `Access.cs` `CanAccess`, `CanManage`.
  - I9 A pull returns only the caller's households and lists. Enforced: `SyncService.cs` `PullAsync`.
  - I10 The size of one request is limited, as it holds the write lock. Enforced: `openapi.yaml` `SyncRequest` (`maxItems`).
- sinks: database writes under the global write lock

### S4 Proxies to other services
- paths: `backend/WhatsThere.Api/Controllers/MapTilesController.cs`, `backend/WhatsThere.Api/Controllers/GeocodingController.cs`, `backend/WhatsThere.Api/Controllers/ProductController.cs`, `backend/WhatsThere.Api/Services/Products/**`, `backend/WhatsThere.Api/Services/TileCache.cs`
- reached by: P4
- input: tile coordinates, search text, barcodes; answers of Geoapify and Open Food Facts
- invariants:
  - I11 The Geoapify key stays on the server. Enforced: `MapTilesController.cs`, `GeocodingController.cs`.
- sinks: outgoing requests, cache files

### S5 The apps
- paths: `frontend/app/src/main/**`, `frontend/shared/src/*Main/**`
- reached by: P1 (links), P4 (synced data), the next user of the same device
- input: `whatsthere://invite` links, server answers, names and image addresses from other members
- invariants:
  - I12 A link never replaces a configured server without asking. Enforced: `App.kt` `PendingInviteHandler`.
  - I13 A new session stays only if the local data was checked to belong to its user. Enforced: `AuthRepository.kt` `startSession`.
  - I14 The access token goes only to the configured server. Enforced: `ApiFactory.kt` `authenticatedClient`.
- sinks: sending passwords, the local database, the outbox

### S7 The pantry panel
- paths: `firmware/main/**`, `frontend/shared/src/**/PanelSetup*`, `backend/WhatsThere.Api/Controllers/PanelController.cs`
- reached by: whoever is in radio range during setup, whoever can touch the panel
- input: Wi-Fi name and password, server address, invite code
- invariants:
  - I16 The setup data travels only inside the panel's own WPA2 network, whose key is new at every start and shown only on its screen. Enforced: `firmware/main/main.c` `app_main`, `net.c` `net_setup_start`.
  - I17 The panel accepts a setup only while it is in no other network. Enforced: `firmware/main/main.c` `run_setup`.
- accepted: whoever stands at the panel can change quantities and tick items off without signing in.
- accepted: the panel's flash is not encrypted, so whoever takes it can read the Wi-Fi password and the panel's own account. The account is an ordinary member and can be deleted by an admin.
- accepted: the panel runs whatever firmware its server gives it (over HTTPS, without a further signature). Whoever controls the server has the household's data anyway.
- sinks: sending the invite code and the panel's password, its flash

### S6 Build and deployment
- paths: `.github/workflows/**`, `deploy/**`, `compose.yaml`, `backend/WhatsThere.Api/Dockerfile`
- reached by: P6
- input: release tags, environment variables
- invariants:
  - I15 No secret has a usable default; the server refuses to start without a JWT key. Enforced: `Program.cs` (`Jwt:Key`).
- sinks: the signed APK, the published server image

## Global invariants
- G1 Every endpoint needs a session except health, sign-in, registration, refresh, logout, the invite page and the web app's files. Enforced: `[Authorize]` on the controllers, `HttpSecurityTest.cs` `ProtectedEndpointsNeedALogin`.
- G2 All decisions about who may sign in or stay signed in are made while holding the database write lock. Enforced: `SyncSequence.cs` `LockAsync`.
