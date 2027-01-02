<img src="docs/icon.png" alt="" width="96" align="right">

# What's There?

A self-hosted pantry and shopping list app for a household. The Android app works fully offline
and syncs with your own server when it can. Everyone in the family shares the pantry and the
lists they choose to share.

Started as a university project (C# Advanced and Mobile Application Development II at University
West), then finished into an app a family can actually run.

## Features

- **Offline first:** everything works without a connection; changes sync automatically later.
- **Households:** share a pantry with your family. A user can belong to several households.
- **Shopping lists:** as many as you like, each private or shared with a household.
- **Barcode scanning:** product names, pictures, Nutri-Score, allergens and nutrition come from
  Open Food Facts, cached on your server and refreshed monthly. Tap a product picture for the details.
- **Aisles and notes:** items are grouped by store aisle (set automatically for scanned products)
  and can carry a note such as "the organic one".
- **Where things are kept:** the pantry is grouped by fridge, freezer and cupboard.
- **Share a list as text** with someone who doesn't use the app, e.g. in a messenger.
- **Restock:** give a pantry item a target amount and it lands on the shopping list when it runs low.
- **Alternatives:** other brands or stores of a product form one entry. Each keeps its own stock, the target amount counts for all.
- **Notifications:** "Ben added bread" when someone adds to a shared list while the app is closed.
- **History:** who bought and used up what, plus what you buy most often and roughly how often
  (kept for a year on your server).
- **Undo** after deleting (swipe an item away), **suggestions** while typing, and a **CSV export**
  of all your data. Product details stay available offline.
- **Stores:** save store locations; near a store the app offers to filter the list to it.
- **Smart ordering:** the list learns the order you usually pick items in at each store.
- **Invite codes:** no open sign-up. Members invite family with single-use codes; an admin
  manages users. A code stops working when its creator leaves the household, or changes their
  password or logs out on all devices.
- **Sign-in protection:** after 5 wrong passwords within 15 minutes a username is locked for a
  while on new devices (plus a limit per IP address). Devices the user has signed in on before are
  not locked out by someone else's guesses. Admins see failed sign-ins, get a notification when
  someone keeps trying, and can lift a lock; users can log out on all devices at once.
- **Android app and web app** with the same screens, for phones and desktops (see below).
- English and German, light and dark mode.

## How it works

| Part | Stack |
|------|-------|
| App (Android and web) | Kotlin Multiplatform, Compose Multiplatform, Room 3, Ktor; Android: WorkManager, ML Kit, MapLibre; web: Kotlin/Wasm, SQLite-Wasm in OPFS, BarcodeDetector/zxing-wasm |
| Server | ASP.NET Core 10, EF Core with SQLite, JWT + refresh tokens |
| Contract | `backend/WhatsThere.Api/openapi.yaml` generates the server controllers and the app client |

Sync is the interesting part: the app records every change as an operation in an outbox. The
server applies operations at most once and field by field, adds up quantity changes instead of
overwriting them, and hands out changes by a server-side cursor, so phone clocks don't matter.
Two people changing the same pantry offline end up with the right count. Details:
[`docs/SYNC.md`](docs/SYNC.md).

## Installing the app

The app is not in the Play Store. Each [release](https://github.com/Lau5er/whats-there/releases/latest)
has APKs per CPU type: almost every current phone needs `arm64-v8a`; if unsure, take `universal`.
Android asks once to allow installing apps from your browser or file manager.

**Staying up to date with [Obtainium](https://github.com/ImranR98/Obtainium)** (recommended):
Obtainium installs apps straight from GitHub releases and notifies you about updates.

1. Install Obtainium (from its GitHub releases, F-Droid or IzzyOnDroid).
2. *Add App* → enter `https://github.com/Lau5er/whats-there` → *Add*.
3. When it asks which file to install, pick the `arm64-v8a` APK. To make that stick, set
   *Filter APKs by regular expression* to `arm64-v8a` in the app's settings in Obtainium.

**Or let the app check itself:** after the first sign-in the app asks once whether it should (not
when it was installed by Obtainium or an F-Droid client); later via *About → Check for updates*. It then asks
GitHub once a day for a newer release (GitHub sees your IP address), shows a bar when there is one
and installs it after you confirm; Android asks once for permission to install apps. Forks point
the check at their own releases with the Gradle property `updateRepo=<owner>/<repo>`.

All releases are signed with the same key, so updates install over the existing app and keep its
data. A debug build from Android Studio uses a different key: sync, uninstall it, then install a
release.

## Using it in the browser

Servers installed from the release image also serve the web app at their own address
(`https://whatsthere.example.com/`): same screens and functions as the Android app, for phones and
desktops. It works offline too: the data lives in the browser's own storage (OPFS) and syncs when the
connection is back; the page itself is cached by a service worker. Invite links offer *Open in the
browser* next to *Open in the app*.

Differences: no background sync or notifications while the tab is closed, store detection only while
the tab is open, no in-app updates (the web app is always the server's version). Data is kept per
browser tab: with a second tab open at the same time, that tab only keeps its data until it is
closed. Needs a current browser (Chrome/Edge 119+, Firefox 120+, Safari 18.2+: WebAssembly GC).

## Self-hosting

You need a machine with Docker and a domain with HTTPS in front of it (release builds of the app
only talk HTTPS). Every release publishes a server image for amd64 and arm64 as
`ghcr.io/lau5er/whats-there` (tags `latest`, `1.2` and `1.2.0`); [`deploy/nas/`](deploy/nas/) uses
it without needing the source. To build from source instead:

```bash
git clone <this repository> whats-there && cd whats-there
cp .env.example .env    # set Jwt__Key, your Open Food Facts contact and optionally a Geoapify key
docker compose up -d --build
```

The API now listens on `127.0.0.1:8080`. Put a reverse proxy with HTTPS in front of it; examples
for [Caddy](deploy/Caddyfile), [nginx](deploy/nginx.conf) and
[Traefik](deploy/traefik.compose.yaml) are in `deploy/`.
To run the prebuilt image (e.g. on a NAS, behind a reverse proxy or a Cloudflare Tunnel), see [`deploy/nas/`](deploy/nas/).

**First account:** open the app, enter your server address and create an account. The very first
account on a fresh server needs no invite code and becomes the admin. Until that account exists,
anyone who can reach the server could claim it, so create it right after starting the server (or
before opening it to the internet). Alternatively create the admin on the command line:

```bash
docker compose exec api dotnet WhatsThere.Api.dll create-user anna --admin --household "Family"
```

If every admin is locked out after wrong passwords, lift the lock on the command line:

```bash
docker compose exec api dotnet WhatsThere.Api.dll unlock-user anna
```

Everyone else joins by invite: *Invite* shows a QR code and a link (`https://<server>/invite/<code>`)
to share. Opening it on a phone with the app installed fills in server and code; without the app,
the page links to the download (`App__DownloadUrl`, default: this repository's releases). The admin
can also create accounts under *Administration*, make other users admins or take the role away again
(never their own, so one admin always remains), and see who is locked after wrong passwords and until when.

### Backups

All data lives in the `whatsthere-data` volume (`/data` in the container). The `backup` command
writes a consistent copy while the server keeps running, but it writes **into that same volume**.
A backup only protects you once it is copied out, ideally to another machine or a NAS:
`docker compose down -v`, a broken disk or a reinstalled server would take both with them.

```bash
# Create a backup and copy it to ./backups on the host
docker compose exec api dotnet WhatsThere.Api.dll backup /data/backups/latest.db \
  && docker compose cp api:/data/backups/latest.db "./backups/whatsthere-$(date +%F).db" \
  && docker compose exec api rm /data/backups/latest.db

# Nightly at 3:00 via cron (run from the repository folder), then sync ./backups off the machine
# 0 3 * * * cd /path/to/whats-there && mkdir -p backups && <the three commands above>

# Restore: stop, put the backup in place as whatsthere.db, start
docker compose stop api
docker compose cp ./backups/whatsthere-YYYY-MM-DD.db api:/data/whatsthere.db
docker compose start api
```

**Updates:** `git pull && docker compose up -d --build`. Database migrations run on start; take a
backup first.

### Configuration

| Variable | Required | Purpose |
|----------|----------|---------|
| `Jwt__Key` | yes | Signs login tokens; at least 32 characters (`openssl rand -base64 48`) |
| `OpenFoodFacts__UserAgent` | yes | Your contact, as Open Food Facts asks of API clients |
| `Geoapify__ApiKey` | no | Address search and the store map; the key never leaves the server |
| `Geoapify__TileCacheMaxMegabytes` | no | Size limit of the map tile cache (default 500); the oldest tiles go first |
| `PORT` | no | Host port, default 8080 |
| `BIND_ADDRESS` | no | `127.0.0.1` (default, proxy on the same machine) or `0.0.0.0` (proxy/tunnel elsewhere) |

Login, registration and invite codes are limited to 10 attempts per minute per client IP
(IPv6: per /64 network).

## Development

With Nix, `nix develop` provides the .NET 10 SDK, JDK 25 and `dotnet-ef` (the Android SDK comes
from Android Studio at `~/Android/Sdk`). Without Nix, install the .NET 10 SDK and Android Studio.

```bash
# Server settings for development (stored outside the repo)
cd backend/WhatsThere.Api
dotnet user-secrets set "Jwt:Key" "$(openssl rand -base64 48)"
dotnet user-secrets set "OpenFoodFacts:UserAgent" "WhatsThere/1.0 (you@example.com)"
dotnet user-secrets set "Geoapify:ApiKey" "YOUR_KEY"            # optional
dotnet user-secrets set "Seed:Username" "anna"                   # optional demo admin
dotnet user-secrets set "Seed:Password" "a-dev-password"
cd ../..

dotnet run --project backend/WhatsThere.Api --launch-profile http   # http://localhost:5114
```

The code shared by both apps is in `frontend/shared` (`commonMain`; Android-only parts in `androidMain`,
browser parts in `wasmJsMain`); `frontend/app` only hosts it on Android. The web app:

```bash
# The web app talks to the server it is loaded from, so let the local server serve it:
cd frontend && ./gradlew :shared:wasmJsBrowserDistribution
cp -r shared/build/dist/wasmJs/productionExecutable ../backend/WhatsThere.Api/wwwroot
```

Open `frontend` in Android Studio and run the `app` configuration. In the emulator, use the server
address `http://10.0.2.2:5114`. On a phone connected by USB, `adb reverse tcp:5114 tcp:5114` and
`http://localhost:5114` work without opening any firewall port. Debug builds allow plain HTTP.

Tests:

```bash
cd backend && dotnet test                                    # server: sync, permissions, HTTP security (tokens, headers, login limits)
cd frontend && ./gradlew :shared:testAndroidHostTest         # app logic (op rules, smart ordering, token refresh, ...)
cd frontend && ./gradlew :shared:connectedAndroidDeviceTest  # on an emulator: database migrations, back navigation, barcode reading
cd frontend && ./gradlew :shared:detekt                      # static analysis (rules in shared/detekt.yml)
```

Browser tests of the web app (Playwright, Chromium) start their own server with a fresh database and use
the web app in its `wwwroot`, so build that first (see above). They cover signing in with the keyboard,
offline use, the scanner (with a fake camera showing a barcode), the desktop layout and the security headers:

```bash
cd frontend/e2e && npm ci && npx playwright install chromium && npx playwright test
# NixOS: CHROME_PATH=$(which chromium) npx playwright test
```

CI runs all of these on every push, plus a size budget for the web app and Dependabot for dependency updates.

Changing the app's local database: raise `version` in `AppDatabase`, add a `Migration` next to the
existing ones and extend `MigrationTest`. The exported schemas in `frontend/shared/schemas/` belong in
git. Updates must never drop local data, since the outbox may hold changes that are not synced yet.

### Pantry panel
`firmware/` runs on Espressif's ESP32-P4-Function-EV-Board (chip revision 3.x) with its 7" touchscreen. It
shows the household's pantry, with buttons to change the quantities and a search, and its shopping lists to tick off. Tapping a pantry item puts
it on the list. With a GM67 barcode scanner on the pin header (`firmware/main/scanner.h`) packages are booked out, or in, by holding
them in front of it. `firmware/enclosure/panel.scad` is a case to print.
It is set up from the app (Households > Set up panel) or at the touchscreen and registers its own user, which can never
be an admin.

Updates come with the server: the server image carries the firmware of the same release, and a signed-in panel
installs it while its display is dark (looking once an hour), or at once with the "Update" button behind the gear. A new
firmware that cannot reach the server is replaced by the one before. Only the first installation needs USB:
On NixOS, with ESP-IDF v6.1 installed in `~/.espressif`:
```
nix run .#idf -- -p /dev/ttyACM0 flash monitor
```
A build from the repository calls itself "dev" and does not update on its own; set `PANEL_VERSION` to change that.
`firmware/test/run.sh` tests its sync logic on the PC (after a build, which fetches cJSON).

## Releasing

Release builds are minified with R8 and only talk to servers over HTTPS.

1. Create a signing key once and keep it safe; losing it means users must reinstall instead of
   updating:

   ```bash
   keytool -genkeypair -keystore release.jks -alias whatsthere \
     -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Add these repository secrets on GitHub: `KEYSTORE_BASE64` (`base64 -w0 release.jks`),
   `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
3. Push a tag such as `v1.0.0` (`git tag v1.0.0 && git push origin v1.0.0`). The tag is the version
   of everything: the app shows it, the image and the GitHub release are named after it. The `Release` workflow
   - builds signed APKs and attaches them to a GitHub release: one per CPU type (most phones need
     `arm64-v8a`, about 29 MB) and a universal one that runs everywhere (about 73 MB), and
   - builds the web app and the panel's firmware and publishes the server image with them to `ghcr.io/<owner>/<repo>` as
     `1.0.0`, `1.0` and `latest`.
4. After the first release, make the image public once: GitHub → your profile → *Packages* →
   the package → *Package settings* → *Change visibility* → Public. New packages start private.

Locally, set `WHATSTHERE_KEYSTORE`, `WHATSTHERE_KEYSTORE_PASSWORD`, `WHATSTHERE_KEY_ALIAS` and
`WHATSTHERE_KEY_PASSWORD`, then run `./gradlew assembleRelease` in `frontend/`.

## Background

The original course specification, wireframes and both course reports are in
[`docs/uni/`](docs/uni/). [`docs/ROADMAP.md`](docs/ROADMAP.md) records the decisions made
while turning the course project into a self-hosted app.

Most of the work after the course was done with an AI coding assistant (Claude by Anthropic):
I set the direction and made the decisions, tested on real devices and reviewed the changes;
the assistant wrote much of the code and documentation.

## License

Copyright (C) 2026 Lau5er

[GNU Affero General Public License v3.0](LICENSE). You may use, change and share this project.
If you run a modified version as a service for others, you have to offer them its source code
under the same license.

**Additional permission under GNU AGPL version 3 section 7:** If you modify this program, or any
covered work, by linking or combining it with Google ML Kit (or a modified version of that
library), containing parts covered by the terms of the Google ML Kit Terms of Service, the
licensors of this program grant you additional permission to convey the resulting work.

Third-party components, their licenses and the data sources are listed in
[`THIRD-PARTY-NOTICES.md`](backend/WhatsThere.Api/THIRD-PARTY-NOTICES.md) (also included in the server image).
