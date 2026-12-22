# NAS deployment with Cloudflare Tunnel

1. **Tunnel:** In Cloudflare Zero Trust, create a tunnel (*Networks → Tunnels → Create*, type
   *Cloudflared*, environment *Docker*) and copy its token. Add a **public hostname**, e.g.
   `whatsthere.example.com`, with service type `HTTP` and URL `api:8080`.
2. **Image:** import `whatsthere-api-1.0.0-amd64.tar` in your NAS Docker app, or on the command line:
   `docker load -i whatsthere-api-1.0.0-amd64.tar`.
3. **Config:** put `compose.yaml` and `.env` (from `.env.example`) in one folder and fill in `.env`.
4. **Start:** create a project from that folder in the NAS Docker app, or run `docker compose up -d`.
5. **First account:** right away, open the app, enter `https://whatsthere.example.com` and create
   the admin account. Until then anyone reaching the URL could claim it. Alternatively:
   `docker compose exec api dotnet WhatsThere.Api.dll create-user <name> --admin --household "Family"`.

If the app gets HTTP 403 from Cloudflare, turn off *Bot Fight Mode* or add a WAF skip rule for this
hostname: the app is not a browser and cannot solve challenges.

Backups: `docker compose exec api dotnet WhatsThere.Api.dll backup`, then copy the file out of
`/data/backups` (see the main README). Updates: load the new image, change the tag in
`compose.yaml`, `docker compose up -d`.
