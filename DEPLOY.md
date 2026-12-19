# Deploying clippull

## Live right now (temporary URL)

The app is running on this machine behind a free Cloudflare quick tunnel:

- Local: `http://127.0.0.1:8000`
- Public: the `https://*.trycloudflare.com` URL printed by `./start.sh`

Start or restart both the server and the tunnel:

```bash
cd /home/ubuntu/clippull
./start.sh
```

A quick tunnel is free, needs no account, and gives real HTTPS, but the
hostname is random and changes every time the tunnel restarts. It also dies
with the machine (or when Android kills the background process). Good for
showing the site to someone today, not for a permanent address.

---

## Permanent free URL: Render (free subdomain, no domain purchase)

Render's free web-service tier gives you a stable `https://<name>.onrender.com`
address and can build this repo's `Dockerfile` as-is. `render.yaml` is included.

1. Push this folder to a GitHub repository (it is already a git repo):

   ```bash
   cd /home/ubuntu/clippull
   git add -A && git commit -m "clippull"
   gh repo create clippull --private --source=. --push   # or push manually
   ```

2. Create a free account at <https://render.com>.
3. **New → Blueprint**, pick the repo (or open
   <https://render.com/deploy?repo=https://github.com/akinbinujames8-ux/clippull>).
   Render reads `render.yaml` and deploys.
4. You get a stable URL like `https://clippull.onrender.com` (rename the service
   to change it).
5. Point the Android app at it and rebuild once: set the repository variable
   `SITE_URL` to the Render URL, then run the **Android APK** workflow. Existing
   installs receive that build through the in-app update prompt.

Every push to `master` should redeploy the backend and frontend. If Render's
GitHub auto-deploy is not firing, copy the service's **Deploy Hook** URL
(Settings → Build & Deploy → Deploy Hook) and save it as the GitHub secret
`RENDER_DEPLOY_HOOK`; the `Deploy Render` workflow then triggers a deploy on
every push. All app users get web-side changes on their next launch without
installing a new APK; native shell changes are delivered through the in-app
update dialog described in the README.

The Docker image includes `usque` (free Cloudflare WARP in userspace): the
entrypoint registers a WARP device and starts a local SOCKS5 proxy, and yt-dlp
uses it via `YTDLP_PROXY`. This is what lets YouTube work from Render's
datacenter IP; check `/api/health` for `"proxy": true`.

Free-tier caveats:

- 512 MB RAM — fine for clips, tight for very large 4K files.
- The instance sleeps after ~15 minutes idle; the next visit takes ~30–60 s
  to wake. Progress requests keep it awake while a download runs.
- 100 GB/month outbound on the free plan.

Koyeb and Railway work the same way if you prefer their free subdomains.
For a completely free custom name, a hosting platform's subdomain is the
realistic route — no free registry can point at a machine behind CGNAT.

---

## Custom domain via a Cloudflare named tunnel

Free subdomain registries (is-a.dev, js.org, …) only hand out DNS records
through a GitHub pull request. A Cloudflare **named** tunnel needs a zone in
your Cloudflare account, so this route needs *a domain you control* — the
registries alone are not enough. If you own one (even a ~$1/year TLD), this is
the cleanest permanent setup:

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

On Render, set them under **Environment** (the blueprint asks for them on
first deploy). `/ads.txt` is generated from `ADSENSE_CLIENT` automatically.
AdSense approval is separate from deployment and can take days; tool-only
pages with little text are often rejected.
