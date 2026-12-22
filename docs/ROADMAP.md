# Roadmap: from university project to self-hosted family app

Goal: portfolio/demo **and** self-hosted for a family. Decisions made 2026-12-21.

## Decisions

- **Users:** no open registration. The first user on a fresh server registers without a code and becomes admin. The admin creates users directly
  (in the app or via a CLI command in the container) **and** can issue invite codes
  (single use, expiring, bound to a household).
- **Households:** a user can belong to several households. All members are equal (no roles):
  members invite, rename and leave; only admins remove others. The last member leaving deletes it.
  The pantry belongs to a household and is shared by its members.
- **Shopping lists:** several lists per user, each either private or shared with a household.
- **Stores:** global per server instance (one instance = one family).
- **Sync (rewrite):** server-assigned change sequence as the cursor (no client clocks),
  quantities synced as deltas, other fields field-level last-write-wins.
- **Smart ordering:** learn the check-off order per store location and sort the list by it.
- **No expiry dates** (decided after phone testing): one pantry entry can't hold packs with different
  dates, so a single date was misleading. Removed from app, API and database.
- **Look:** light and dark mode follow the system; colors meet WCAG AA.
- **Languages:** German and English; all UI text in `strings.xml`.
- **Database:** stay on SQLite (single file, trivial backups, no extra container).
- **Geoapify key never reaches the client:** map tiles are proxied (and cached) through the backend,
  like geocoding already is. The APK contains no key.
- **Hosting:** the user runs their own reverse proxy. Compose exposes the API only;
  example configs for nginx, Caddy and Traefik.
- **Open Food Facts contact e-mail:** required config (`OpenFoodFacts:UserAgent`), no default in the repo;
  the backend refuses to start without it. Author keeps theirs in user secrets.

## Steps

1. [x] `flake.nix`, CI (GitHub Actions)
2. [x] Backend: households, memberships, lists, admin role, invite codes, `create-user` CLI
3. [x] New sync: backend and app (see `docs/SYNC.md`)
4. [x] App: households, lists, invite registration, admin area, smart ordering, map tile proxy
5. [x] `strings.xml` (de/en), release signing, minify, release workflow
6. [x] Production setup: compose + volume, env config, auth rate limiting, backups, proxy examples, README, first-run admin
