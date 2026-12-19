# Deploying clippull

## Live setup: this machine + Cloudflare tunnel

The app runs on this machine and is exposed through a free Cloudflare quick
tunnel:

- Local: `http://127.0.0.1:8000`
- Public: the `https://*.trycloudflare.com` URL printed by `./start.sh` and
  saved in `.tunnel.log`

Start (or repair) the whole stack — WARP proxy, backend and tunnel — with one
command:

```bash
cd /home/ubuntu/clippull
./start.sh
```

`start.sh` does three things:

1. **Local WARP proxy** — if no working proxy is listening on
   `127.0.0.1:1080`, it downloads `usque` into `~/.cache/clippull-warp`,
   registers a free Cloudflare WARP device (config cached there too) and starts
   the SOCKS5 proxy. The backend then uses it through
   `YTDLP_PROXY=socks5h://127.0.0.1:1080`, which is what lets YouTube work from
   this datacenter IP without cookies.
2. **Backend** — starts `./run.sh` (FastAPI/uvicorn) on port 8000 and waits for
   `/api/health` to answer with `"proxy": true`.
3. **Tunnel** — starts `cloudflared tunnel --url http://127.0.0.1:8000`. If a
   tunnel process exists but its public URL no longer answers, it is replaced
   and a fresh URL is printed.

After a machine reboot or tunnel restart, the `trycloudflare.com` hostname
changes. Run `./start.sh` again; it prints the new URL and updates the
`server-url.txt` asset on the `android-latest` GitHub release so browser
bookmark helpers can find it. The Android app (v1.10+) is native and does not
use the tunnel or the server at all.

A quick tunnel is free and needs no account, but the hostname is random and it
dies with this machine or the cloudflared process. `./start.sh` uses
Cloudflare's HTTP/2 transport (TCP) instead of QUIC because QUIC was unreliable
on this network; keep `./start.sh` handy to bring the website back.

---

## Optional: permanent URL with a Cloudflare named tunnel

If you own a domain (even a ~$1/year TLD), a named tunnel gives you a stable
hostname that survives restarts:

```bash
cloudflared tunnel login                 # pick the domain in Cloudflare
cloudflared tunnel create clippull
cloudflared tunnel route dns clippull clips.example.com
cloudflared tunnel run --url http://127.0.0.1:8000 clippull
```

Run that last command under `nohup`, `systemd`, or `tmux` to keep it alive.
The tunnel survives reboots if you install it as a service:

```bash
sudo cloudflared service install
```

---

## Optional: any Docker host

The included `Dockerfile` bundles ffmpeg, Deno and `usque` (WARP). Its
entrypoint registers WARP automatically and serves the app on `$PORT`
(default 8000). It has been tested end-to-end under 256 MB RAM / 0.25 CPU, so
it also fits small free Docker tiers (e.g. Back4app Containers, which deploys
straight from GitHub). `/api/health` reports `"proxy": true` when WARP is up.

---

## Notes for any public deployment

- The API is public: anyone with the URL can download. `RATE_LIMIT_JOBS`
  (default 8 per IP per 10 minutes) and `MAX_CONCURRENT_DOWNLOADS` (default 3)
  are the built-in brakes.
- For private use, put Cloudflare Access, HTTP basic auth, or a reverse-proxy
  password in front of it.
- Instagram and other login-walled sites need cookies:
  `YTDLP_COOKIES_FILE=/path/to/cookies.txt`.
- Keep yt-dlp current (`pip install -U yt-dlp`) — sites change their players.
- Download only content you have the right to keep.

## Ads

The two ad slots stay hidden until these are set:

| Variable | Example | Where |
|---|---|---|
| `ADSENSE_CLIENT` | `ca-pub-1234567890123456` | AdSense → Account → Settings |
| `ADSENSE_SLOT_TOP` | `1234567890` | AdSense → Ads → By ad unit |
| `ADSENSE_SLOT_BOTTOM` | `0987654321` | AdSense → Ads → By ad unit |

`/ads.txt` is generated from `ADSENSE_CLIENT` automatically. AdSense approval
is separate from deployment and can take days; tool-only pages with little text
are often rejected.
