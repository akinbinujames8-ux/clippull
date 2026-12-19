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

## Android app (native, AdMob)

`android/` is a fully native Kotlin app — no WebView, no server and no tunnel
needed. It runs yt-dlp + FFmpeg on the phone (bundled yt-dlp — no extra
runtime download), fetches video info once and reuses it for the download,
then saves straight to `Downloads/clippull` (or a folder you pick) with the
real filename, so bytes start flowing right after you tap **Download**.

v1.11 adds:
- **Save anywhere** — Android folder picker (`ACTION_OPEN_DOCUMENT_TREE`) for
  a custom save folder, with automatic fallback to `Downloads/clippull`.
- **Real download queue** — active/completed tabs, live percentage, speed and
  remaining time, pause/resume/cancel/retry, and a foreground service so
  downloads continue when the app is minimized. Dropped connections are
  retried automatically and partial files resume.
- **History & stats** — past links with Re-download, plus total files saved
  and storage used.
- **Built-in player, gallery & trimmer** — play downloads inside clippull,
  browse them in a thumbnail gallery, trim a clip before saving or trim any
  downloaded video with the bundled FFmpeg.
- **Subtitles (.srt)** — pick a caption language on the result card.
- **Share sheet intake** — share a link from YouTube/TikTok/Instagram/etc.
  straight to clippull and it starts fetching; Pro can batch shared links.
- **Size estimates, themes, onboarding & clear errors** — approximate size per
  quality, Light/Dark/AMOLED black themes, copy-link tips per platform, and
  friendly messages for private, region-locked or unsupported links.
- **clippull Pro** — one-time in-app purchase (`clippull_pro`) that removes all
  ads, unlocks HD/4K without rewarded ads, and enables batch downloads.
- **Support & feedback** — report a broken link or request a platform from the
  in-app support button (opens a pre-filled GitHub issue, or copies details
  if no browser is available).

GitHub Actions builds it on every push that touches `android/` or the workflow
and attaches the APK to the `android-latest` release:

```
https://github.com/akinbinujames8-ux/clippull/releases/latest/download/clippull-android.apk
```

Install on Android 8+ (64-bit `arm64-v8a`; allow installs from unknown sources).

### Ad placements in the app

| Format | Placement | Frequency |
|---|---|---|
| Adaptive banner | Fixed at the bottom, under the results | Always (hidden for Pro) |
| App Open | Cold start, and return after 15s+ away | At most once per 15 min |
| Rewarded interstitial | After a download is saved; earning the reward grants one free HD unlock | At most once per 60s; falls back to Interstitial if not loaded |
| Interstitial | Fallback after a download is saved | At most once per 60s |
| Rewarded | Opt-in to unlock HD (1080p+) | User-triggered |

After **Fetch**, every available resolution is listed with its estimated size
(for example `1080×1920 video · ~13.5 MB · HD ad`), plus **Best quality (video)**
and **Audio only (MP3)**. HD choices (1080p+) are labeled "· HD ad" and show one
rewarded ad before downloading. Lower qualities and MP3 stay free. A completed
download may show the rewarded interstitial; finishing it adds a free HD unlock
for a later download. The app requests Google UMP consent before loading ads,
so EEA/UK users get the required consent form.

**clippull Pro** (`clippull_pro`, one-time InApp product via Google Play
Billing 7.1.1) removes banner and full-screen ads, bypasses the HD/4K rewarded
gate, and unlocks batch downloads. Entitlement is cached locally for offline
use and restored automatically from Google Play. Live purchases require the
`clippull_pro` product to be created and activated in Play Console under
`com.clippull.app`; a sideloaded GitHub APK shows a clear "billing isn't
available" message instead of failing silently.

AdMob IDs come from repository secrets at build time:

- Repository secret `ADMOB_APP_ID` — `ca-app-pub-…~…`
- Repository secret `ADMOB_BANNER_ID` — banner unit, `ca-app-pub-…/…`
- Repository secret `ADMOB_APP_OPEN_ID` — App Open unit
- Repository secret `ADMOB_INTERSTITIAL_ID` — Interstitial unit
- Repository secret `ADMOB_REWARDED_ID` — Rewarded unit
- Repository secret `ADMOB_REWARDED_INTERSTITIAL_ID` — Rewarded interstitial unit

Create all units under the same AdMob app (package `com.clippull.app`), then
re-run the **Android APK** workflow. If a secret is missing the build falls
back to Google's test unit.

### Online updates

- **App changes** (`android/`): bump `versionCode` and `versionName` in
  `android/app/build.gradle.kts`, then push. Actions builds a
  **release-signed** APK and publishes `clippull-version.json` (with `sha256`
  and size) + the APK to the `android-latest` release.
- **Automatic updates in the app**: on launch and on resume (at most every 6h;
  failed checks retry after 15 min) the app reads
  `https://github.com/akinbinujames8-ux/clippull/releases/latest/download/clippull-version.json`.
  If `versionCode` is newer, it downloads the APK in the background with
  resume support and SHA-256 verification — automatically on Wi-Fi, never
  silently on metered data (tap the update notice to download over mobile
  data) — then checks the package name, version code and signing certificate
  match before opening Android's system installer. If the one-time
  **Install unknown apps** permission is missing, the app explains it once and
  links to the toggle. After the permission is granted, later updates install
  with just Android's normal Install confirmation. No repeated "Update
  available" dialogs.
- **Web app changes** (`frontend/`, `backend/`): served immediately by the local
  server for browser visitors; the Android app does not load the website.

The workflow signs with GitHub secrets `KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Keep a backup of the
keystore: if it is lost, future APKs can't install over existing installs.
Builds from v1.2 onward are release-signed; uninstall any earlier debug-signed
APK once before installing v1.2.

The app uses the native Android clipboard for **Paste** and writes finished
downloads through MediaStore into `Downloads/clippull` (or your chosen folder).
On Android 13+ it asks once for notification permission to show download
progress; on Android 8/9 it asks once for storage permission so files can be
saved to Downloads.

## Hosting

See [DEPLOY.md](DEPLOY.md) for the website's live setup: this machine's backend
and a free Cloudflare quick tunnel, started with `./start.sh`. The Android app
(v1.11+) is native and downloads on-device with yt-dlp + FFmpeg, so it does not
depend on this server or tunnel at all. Browsers use the URL printed by
`./start.sh`.

YouTube blocks plain datacenter IPs ("Sign in to confirm you're not a bot").
`./start.sh` therefore runs `usque` (free Cloudflare WARP) as a local SOCKS5
proxy on `127.0.0.1:1080` and the backend uses it via
`YTDLP_PROXY=socks5h://127.0.0.1:1080` whenever the port is listening. The
`Dockerfile` bundles the same setup for any Docker host.

## Notes

- Only public content is handled by default. Private/paid content needs cookies and is still limited by the platform.
- "No watermark" depends on what the platform serves through its own streams; yt-dlp picks the cleanest available format.
- Keep yt-dlp current (`pip install -U yt-dlp`) when a site changes its player.
- Only download content you have the right to keep.
