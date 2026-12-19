# clippull

A self-hosted video downloader website. Paste a link, pick a quality, keep the file.
Watermark-free where the platform serves a clean stream (TikTok, Instagram, YouTube, X, Facebook, Vimeo, Reddit, SoundCloud and the rest of the yt-dlp extractor list).

## Stack

- **Backend** — FastAPI + [yt-dlp](https://github.com/yt-dlp/yt-dlp)
- **Frontend** — plain HTML/CSS/JS, served by the same FastAPI process
- **Media** — ffmpeg (merging video+audio, MP3 extraction)

## Requirements

- Python 3.10+
- ffmpeg on `PATH` — optional. If it is missing, the backend falls back to the static binary shipped by `imageio-ffmpeg` (installed with the requirements).

## Run it

```bash
cd clippull
./start.sh    # server + public Cloudflare tunnel
```

Or server only:

```bash
cd clippull
./run.sh
```

Or manually:

```bash
cd clippull
python -m venv .venv
source .venv/bin/activate
pip install -r backend/requirements.txt
uvicorn main:app --app-dir backend --reload
```

Open http://localhost:8000. On a phone or another machine on the LAN, use the host's IP: `http://<host-ip>:8000`.

## Configuration

| Env var | Default | Purpose |
|---|---|---|
| `YTDLP_COOKIES_FILE` | empty | Path to a Netscape-format cookies file. Needed for age-restricted, private, or login-walled content (Instagram often needs this). |
| `MAX_CONCURRENT_DOWNLOADS` | `3` | Parallel download jobs before the server answers 429. |
| `DOWNLOAD_SLOT_TIMEOUT` | `45` | Seconds a request waits for a free slot. |
| `RATE_LIMIT_JOBS` | `8` | Downloads allowed per IP inside the rate window. Set `0` to disable. |
| `RATE_LIMIT_WINDOW` | `600` | Rate-limit window in seconds. |
| `JOB_TTL` | `1800` | Seconds a finished job and its temp file are kept before cleanup. |
| `DOWNLOAD_GRACE` | `300` | Extra seconds the file stays downloadable after the first request. Allows probe requests and retries. |
| `ADSENSE_CLIENT` | empty | AdSense publisher ID (`ca-pub-…`). Empty keeps every ad slot hidden. |
| `ADSENSE_SLOT_TOP` | empty | Ad unit slot ID for the banner under the platform chips. |
| `ADSENSE_SLOT_BOTTOM` | empty | Ad unit slot ID for the banner above the footer. |
| `PORT` | `8000` | Used when running `python backend/main.py`. |

Cookies tip: export them from your browser with an extension like "Get cookies.txt LOCALLY" and point `YTDLP_COOKIES_FILE` at the file. Keep it out of version control.

## API

- `POST /api/info` — `{"url": "..."}` → title, uploader, thumbnail, duration, available heights, per-resolution options (width/height/estimated size), audio flag
- `POST /api/jobs` — `{"url": "...", "kind": "video"|"audio", "height": 720}` → `{"id": "..."}`; starts a background download
- `GET /api/jobs/{id}` — current state: status, stage, percent, bytes, speed, eta, filename, error
- `GET /api/jobs/{id}/events` — Server-Sent Events stream of the same state, one event per change
- `GET /api/jobs/{id}/file` — streams the finished file, then deletes the job
- `POST /api/download` — synchronous alternative: streams the finished file in one response
- `GET /api/health` — server + ffmpeg + cookies status

Downloads go to a per-request temp directory that is deleted `DOWNLOAD_GRACE` seconds after the first file request (or after `JOB_TTL` if never fetched). The file can be requested more than once inside that grace window, so download managers that probe a URL first still work.

## Docker

```bash
docker build -t clippull .
docker run --rm -p 8000:8000 clippull
```

With cookies:

```bash
docker run --rm -p 8000:8000 -v "$PWD/cookies.txt:/cookies.txt:ro" \
  -e YTDLP_COOKIES_FILE=/cookies.txt clippull
```

## Ads

Two responsive slots (under the platform chips, above the footer) are built in.
They stay hidden until an AdSense publisher ID is configured:

```bash
export ADSENSE_CLIENT=ca-pub-XXXXXXXXXXXXXXXX
export ADSENSE_SLOT_TOP=1234567890
export ADSENSE_SLOT_BOTTOM=0987654321
```

`/api/config` exposes the setup to the frontend and `/ads.txt` is generated
automatically from the publisher ID. AdSense still has to approve the site —
tool pages with little text are frequently rejected, and downloader sites get
extra scrutiny.

### Any other network (snippet provider)

Fast/auto-approval networks (Adsterra, Monetag, HilltopAds, PropellerAds,
PopAds, …) hand out script snippets instead of approvals. Drop them in
`ads/top.html`, `ads/bottom.html`, `ads/global.html` and set:

```bash
export AD_PROVIDER=snippet
export AD_TOP_FILE=ads/top.html
export AD_BOTTOM_FILE=ads/bottom.html
export AD_GLOBAL_FILE=ads/global.html
```

Banners render in sandboxed iframes; the global file is injected once for
social bars/popunders. See [ads/README.md](ads/README.md).

## Android app (AdMob)

`android/` is a WebView wrapper with native AdMob ads. GitHub Actions builds
it on every push that touches `android/` and attaches the APK to the
`android-latest` release:

```
https://github.com/akinbinujames8-ux/clippull/releases/latest/download/clippull-android.apk
```

Install on Android 8+ (allow installs from unknown sources).

### Ad placements in the app

| Format | Placement | Frequency |
|---|---|---|
| Adaptive banner | Anchored under the WebView | Always |
| App Open | Cold start, and return after 15s+ away | At most once per 15 min |
| Interstitial | After a download is handed to Download Manager | At most once per 60s |
| Rewarded | Opt-in to unlock HD (1080p+) in the app | User-triggered |

HD options are labeled "HD ad" in the app; lower qualities and MP3 stay free.
The app also requests Google UMP consent before loading ads, so EEA/UK users
get the required consent form.

The app ships with Google's AdMob **test** IDs and the current tunnel URL. To
use your own:

- Repository variable `SITE_URL` — your deployed server, e.g. the Render URL
- Repository secret `ADMOB_APP_ID` — `ca-app-pub-…~…`
- Repository secret `ADMOB_BANNER_ID` — banner unit, `ca-app-pub-…/…`
- Repository secret `ADMOB_APP_OPEN_ID` — App Open unit
- Repository secret `ADMOB_INTERSTITIAL_ID` — Interstitial unit
- Repository secret `ADMOB_REWARDED_ID` — Rewarded unit

Any secret left unset falls back to Google's test unit. Create all four units
under the same AdMob app (package `com.clippull.app`), then re-run the **Android
APK** workflow.

### Online updates

- **Web UI / backend changes** (`frontend/`, `backend/`): push to `master` and
  deploy. The app is a WebView shell, so every installed user gets the new UI on
  the next launch — no APK needed. Frontend assets are served with
  `Cache-Control: no-cache` and version query strings, so WebViews revalidate
  instead of reusing stale JS/CSS. To deploy Render automatically on every push,
  add the Render **Deploy Hook** URL as the `RENDER_DEPLOY_HOOK` GitHub secret
  (the `Deploy Render` workflow calls it).
- **Native shell changes** (`android/`): bump `versionCode` and `versionName`
  in `android/app/build.gradle.kts`, then push. Actions builds a
  **release-signed** APK and publishes `clippull-version.json` + the APK to the
  `android-latest` release. On launch (and every 6h), the app reads
  `https://github.com/akinbinujames8-ux/clippull/releases/latest/download/clippull-version.json`;
  if `versionCode` is newer it shows an **Update available** dialog (at most
  once per 24h per version). **Update** opens the APK download in the browser,
  and the install replaces the existing app because the signing key is stable.

The workflow signs with GitHub secrets `KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Keep a backup of the
keystore: if it is lost, future APKs can't install over existing installs.
Builds from v1.2 onward are release-signed; uninstall any earlier debug-signed
APK once before installing v1.2.

The gear in the top-right corner of the app lets you change the server URL at
runtime without rebuilding. The paste button uses the native Android clipboard
through the app's JS bridge, and finished downloads are handed straight to
Android's Download Manager with the real filename (no WebView probe request).

## Hosting

See [DEPLOY.md](DEPLOY.md) for the live Cloudflare tunnel, a permanent free
subdomain on Render, and custom-domain options. For online updates to reach
every user reliably, point the app at a stable server URL (Render) via the
`SITE_URL` repository variable — the quick tunnel hostname changes on restart.

YouTube blocks plain datacenter IPs ("Sign in to confirm you're not a bot").
The `Dockerfile` therefore installs `usque`, registers a free Cloudflare WARP
device at container start, exposes it as a local SOCKS5 proxy on
`127.0.0.1:1080`, and sets `YTDLP_PROXY=socks5h://127.0.0.1:1080`. The backend
routes yt-dlp through that proxy whenever the port is listening, so YouTube and
other sites work from Render (and any datacenter host) without cookies. If WARP
cannot register, downloads fall back to a direct connection. Deno is installed
as yt-dlp's JavaScript runtime.

The `Keep server awake` workflow pings `/api/health` every 5 minutes during
05:00-01:00 WAT so Render's free instance does not sleep during the day.

## Notes

- Only public content is handled by default. Private/paid content needs cookies and is still limited by the platform.
- "No watermark" depends on what the platform serves through its own streams; yt-dlp picks the cleanest available format.
- Keep yt-dlp current (`pip install -U yt-dlp`) when a site changes its player.
- Only download content you have the right to keep.
