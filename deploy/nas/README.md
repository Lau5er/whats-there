# NAS deployment behind an existing Cloudflare Tunnel

For a NAS that already runs a `cloudflared` container with a connected tunnel.

1. **Network:** find the Docker network of your cloudflared container:
   `docker inspect <cloudflared-container> --format '{{json .NetworkSettings.Networks}}'`.
   If it only uses the default `bridge` network, create one and attach cloudflared to it:
   `docker network create cloudflared && docker network connect cloudflared <cloudflared-container>`.
2. **Image:** import `whatsthere-api-1.0.0-amd64.tar` in your NAS Docker app, or
   `docker load -i whatsthere-api-1.0.0-amd64.tar`.
3. **Config:** put `compose.yaml` and `.env` (from `.env.example`) in one folder; set
   `TUNNEL_NETWORK` to the network name from step 1 and fill in the rest.
4. **Start:** create a project from that folder in the NAS Docker app, or `docker compose up -d`.
5. **Tunnel route:** in Cloudflare Zero Trust, add a public hostname to your tunnel, e.g.
   `whatsthere.example.com`, service type `HTTP`, URL `whatsthere-api:8080`.
   (Without a shared network: publish the port as described in `compose.yaml` and use
   `<NAS-IP>:8080` instead.)
6. **First account:** right away, open the app, enter `https://whatsthere.example.com` and create
   the admin account. Until then anyone reaching the URL could claim it. Alternatively:
   `docker compose exec api dotnet WhatsThere.Api.dll create-user <name> --admin --household "Family"`.

If the app gets HTTP 403 from Cloudflare, turn off *Bot Fight Mode* or add a WAF skip rule for this
hostname: the app is not a browser and cannot solve challenges.

Backups: `docker compose exec api dotnet WhatsThere.Api.dll backup`, then copy the file out of
`/data/backups` (see the main README). Updates: load the new image, change the tag in
`compose.yaml`, `docker compose up -d`.
