# Running the prebuilt image (e.g. on a NAS)

The app needs HTTPS (release builds refuse plain HTTP), so put the API behind a reverse proxy, a
Cloudflare Tunnel, or both. The API itself listens on plain HTTP, port 8080 on the NAS.

1. **Image:** import `whatsthere-api-1.0.0-amd64.tar` in your NAS Docker app, or
   `docker load -i whatsthere-api-1.0.0-amd64.tar`.
2. **Config:** put `compose.yaml` and `.env` (from `.env.example`) in one folder and fill in `.env`.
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

Backups: `docker compose exec api dotnet WhatsThere.Api.dll backup`, then copy the file out of
`/data/backups` (see the main README). Updates: load the new image, change the tag in
`compose.yaml`, `docker compose up -d`.
