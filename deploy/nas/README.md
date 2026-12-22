# Running the prebuilt image (e.g. on a NAS)

The app needs HTTPS (release builds refuse plain HTTP), so put the API behind a reverse proxy, a
Cloudflare Tunnel, or both. The API itself listens on plain HTTP, port 8080 on the NAS.

1. **Image:** nothing to do if the NAS can reach GitHub: compose pulls `IMAGE` from `.env`
   (`ghcr.io/lau5er/whats-there`, amd64 and arm64). Offline alternative: import an image `.tar`
   in the NAS Docker app (or `docker load -i <file>.tar`) and set `IMAGE` to its name.
2. **Config:** put `compose.yaml` and `.env` (from `.env.example`) in one folder and fill in `.env`.
   **Create a folder `data` next to them yourself** (in the NAS file manager or `mkdir data`), so it
   belongs to your user, and set `PUID`/`PGID` to your user's IDs (`id` via SSH; often 1000).
   Database, backups and map cache end up in `data/`, so your NAS backup covers them.
3. **Start:** create a project from that folder in the NAS Docker app, or `docker compose up -d`.
4. **HTTPS in front**, any of these:
   - **Reverse proxy + port forwarding** (Nginx Proxy Manager, Caddy, Traefik, ...): forward ports
     80/443 on your router to the proxy, add a host such as `whatsthere.example.com` with target
     `http://<NAS-IP>:8080` and a Let's Encrypt certificate. Examples for Caddy, nginx and Traefik
     are in `../` (`deploy/` in the repository). The proxy must send `X-Forwarded-For` (all of the
     above do), so login rate limiting sees the real client.
   - **Cloudflare Tunnel** (no open ports): add a public hostname to your tunnel with service type
     `HTTP` and URL `<NAS-IP>:8080`. If the app gets HTTP 403, turn off *Bot Fight Mode* or add a
     WAF skip rule for this hostname; the app is not a browser and cannot solve challenges.
   - If the proxy or cloudflared runs as a container, you can instead join its Docker network
     (commented block in `compose.yaml`) and target `whatsthere-api:8080` without publishing a port.
5. **First account:** right away, open the app, enter `https://whatsthere.example.com` and create
   the admin account. Until then anyone reaching the URL could claim it. Alternatively:
   `docker compose exec api dotnet WhatsThere.Api.dll create-user <name> --admin --household "Family"`.

Backups: `docker compose exec api dotnet WhatsThere.Api.dll backup` writes a consistent copy to
`data/backups/`; copy it somewhere else as well (another device or cloud). If the server refuses to
start with "data folder is not writable", fix the owner of `data/` or `PUID`/`PGID`. Updates: with `:latest`, `docker compose pull && docker compose up -d`; with a pinned version,
change the tag in `.env` first. Take a backup before updating.
