from __future__ import annotations

import asyncio
import ipaddress
import json
import os
import re
import shutil
import socket
import tempfile
import threading
import time
import uuid
from collections import defaultdict, deque
from contextlib import asynccontextmanager
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Literal
from urllib.parse import urlparse

import yt_dlp
from fastapi import BackgroundTasks, FastAPI, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, PlainTextResponse, StreamingResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, field_validator

BASE_DIR = Path(__file__).resolve().parent
FRONTEND_DIR = BASE_DIR.parent / "frontend"

MAX_CONCURRENT_DOWNLOADS = max(1, int(os.getenv("MAX_CONCURRENT_DOWNLOADS", "3")))
DOWNLOAD_SLOT_TIMEOUT = float(os.getenv("DOWNLOAD_SLOT_TIMEOUT", "45"))
COOKIES_FILE = os.getenv("YTDLP_COOKIES_FILE", "").strip()
MAX_URL_LENGTH = 2048

JOB_TTL = float(os.getenv("JOB_TTL", "1800"))
DOWNLOAD_GRACE = max(0.0, float(os.getenv("DOWNLOAD_GRACE", "300")))
RATE_LIMIT_JOBS = int(os.getenv("RATE_LIMIT_JOBS", "8"))
RATE_LIMIT_WINDOW = float(os.getenv("RATE_LIMIT_WINDOW", "600"))

ADSENSE_CLIENT = os.getenv("ADSENSE_CLIENT", "").strip()
ADSENSE_SLOT_TOP = os.getenv("ADSENSE_SLOT_TOP", "").strip()
ADSENSE_SLOT_BOTTOM = os.getenv("ADSENSE_SLOT_BOTTOM", "").strip()

AD_PROVIDER = os.getenv("AD_PROVIDER", "").strip().lower()
AD_TOP_FILE = os.getenv("AD_TOP_FILE", "").strip()
AD_BOTTOM_FILE = os.getenv("AD_BOTTOM_FILE", "").strip()
AD_GLOBAL_FILE = os.getenv("AD_GLOBAL_FILE", "").strip()
ADS_TXT = os.getenv("ADS_TXT", "").strip()
YTDLP_YOUTUBE_CLIENTS = os.getenv("YTDLP_YOUTUBE_CLIENTS", "").strip()
YTDLP_PROXY = os.getenv("YTDLP_PROXY", "").strip()
_proxy_state: dict[str, Any] = {"at": 0.0, "ok": False}


def _env_int(name: str, default: int, low: int, high: int) -> int:
    try:
        value = int(os.getenv(name, str(default)))
    except ValueError:
        value = default
    return max(low, min(high, value))


AD_TOP_HEIGHT = _env_int("AD_TOP_HEIGHT", 100, 50, 800)
AD_BOTTOM_HEIGHT = _env_int("AD_BOTTOM_HEIGHT", 100, 50, 800)

MEDIA_TYPES = {
    "mp4": "video/mp4",
    "m4v": "video/mp4",
    "webm": "video/webm",
    "mkv": "video/x-matroska",
    "mov": "video/quicktime",
    "avi": "video/x-msvideo",
    "flv": "video/x-flv",
    "mp3": "audio/mpeg",
    "m4a": "audio/mp4",
    "opus": "audio/opus",
    "ogg": "audio/ogg",
    "wav": "audio/wav",
    "aac": "audio/aac",
}

_ANSI = re.compile(r"\x1b\[[0-9;]*m")
_slots = threading.BoundedSemaphore(MAX_CONCURRENT_DOWNLOADS)


def _find_ffmpeg() -> str | None:
    system = shutil.which("ffmpeg")
    if system:
        return system
    try:
        import imageio_ffmpeg

        return imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:
        return None


FFMPEG_PATH = _find_ffmpeg()


def _read_snippet(path_value: str) -> str:
    if not path_value:
        return ""
    path = Path(path_value)
    if not path.is_absolute():
        path = BASE_DIR.parent / path
    try:
        return path.read_text(encoding="utf-8").strip()
    except OSError:
        return ""


def _ad_config() -> dict[str, Any]:
    top = _read_snippet(AD_TOP_FILE)
    bottom = _read_snippet(AD_BOTTOM_FILE)
    global_snippet = _read_snippet(AD_GLOBAL_FILE)

    provider = AD_PROVIDER
    if provider not in ("adsense", "snippet"):
        if ADSENSE_CLIENT:
            provider = "adsense"
        elif top or bottom or global_snippet:
            provider = "snippet"
        else:
            provider = "none"

    if provider == "adsense" and ADSENSE_CLIENT:
        return {
            "enabled": bool(ADSENSE_SLOT_TOP or ADSENSE_SLOT_BOTTOM),
            "provider": "adsense",
            "client": ADSENSE_CLIENT,
            "slots": {"top": ADSENSE_SLOT_TOP, "bottom": ADSENSE_SLOT_BOTTOM},
        }

    if provider == "snippet":
        return {
            "enabled": bool(top or bottom or global_snippet),
            "provider": "snippet",
            "top": {"html": top, "height": AD_TOP_HEIGHT},
            "bottom": {"html": bottom, "height": AD_BOTTOM_HEIGHT},
            "global": global_snippet,
        }

    return {"enabled": False, "provider": "none"}


@dataclass
class Job:
    id: str
    url: str
    kind: str
    height: int | None
    status: str = "queued"
    stage: str = "queued"
    percent: float | None = None
    speed: float | None = None
    eta: int | None = None
    downloaded: int = 0
    total: int | None = None
    filename: str | None = None
    error: str | None = None
    path: Path | None = None
    tmpdir: Path | None = None
    expected_bytes: int | None = None
    done_bytes: int = 0
    created: float = field(default_factory=time.time)
    updated: float = field(default_factory=time.time)
    cleanup_after: float | None = None


_jobs: dict[str, Job] = {}
_jobs_lock = threading.Lock()
_rate_lock = threading.Lock()
_rate_hits: dict[str, deque[float]] = defaultdict(deque)


def _reap_jobs() -> None:
    while True:
        time.sleep(60)
        now = time.time()
        cutoff = now - JOB_TTL
        stale: list[Job] = []
        with _jobs_lock:
            for job_id, job in list(_jobs.items()):
                if job.status in ("ready", "error") and (
                    job.updated < cutoff
                    or (job.cleanup_after is not None and job.cleanup_after <= now)
                ):
                    stale.append(_jobs.pop(job_id))
        for job in stale:
            if job.tmpdir:
                shutil.rmtree(job.tmpdir, ignore_errors=True)


@asynccontextmanager
async def lifespan(_app: FastAPI):
    threading.Thread(target=_reap_jobs, daemon=True).start()
    yield


app = FastAPI(title="clippull", version="1.1.0", lifespan=lifespan)
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
    expose_headers=["Content-Disposition"],
)


@app.middleware("http")
async def frontend_revalidate(request: Request, call_next):
    response = await call_next(request)
    path = request.url.path
    if not path.startswith("/api/") and path != "/ads.txt":
        response.headers["Cache-Control"] = "no-cache"
    return response


def validate_public_url(value: str) -> str:
    value = value.strip()
    if not value:
        raise ValueError("Paste a video URL.")
    if len(value) > MAX_URL_LENGTH:
        raise ValueError("That URL is too long.")

    parsed = urlparse(value)
    if parsed.scheme not in ("http", "https"):
        raise ValueError("Only http(s) URLs are supported.")
    host = parsed.hostname
    if not host:
        raise ValueError("That URL has no host.")

    port = parsed.port or (443 if parsed.scheme == "https" else 80)
    if port not in (80, 443):
        raise ValueError("Only standard web ports are supported.")

    try:
        addresses = socket.getaddrinfo(host, port, type=socket.SOCK_STREAM)
    except socket.gaierror as exc:
        raise ValueError("Could not resolve that host.") from exc

    for address_info in addresses:
        try:
            address = ipaddress.ip_address(address_info[4][0].split("%")[0])
        except ValueError as exc:
            raise ValueError("That URL points to a non-public address.") from exc
        if not address.is_global:
            raise ValueError("That URL points to a non-public address.")
    return value


class UrlRequest(BaseModel):
    url: str

    @field_validator("url")
    @classmethod
    def _valid_url(cls, value: str) -> str:
        return validate_public_url(value)


class DownloadRequest(UrlRequest):
    kind: Literal["video", "audio"] = "video"
    height: int | None = None

    @field_validator("height")
    @classmethod
    def _valid_height(cls, value: int | None) -> int | None:
        if value is not None and not (120 <= value <= 4320):
            raise ValueError("Pick a height between 120 and 4320.")
        return value


def _youtube_args(clients: str | None = None) -> dict[str, Any]:
    raw = (clients if clients is not None else YTDLP_YOUTUBE_CLIENTS).strip()
    values = [value.strip() for value in raw.split(",") if value.strip()]
    if not values:
        return {}
    return {"extractor_args": {"youtube": {"player_client": values}}}


def _proxy_available() -> bool:
    """Use YTDLP_PROXY when its local port is listening (e.g. local WARP proxy)."""
    if not YTDLP_PROXY:
        return False
    now = time.monotonic()
    if now - _proxy_state["at"] < 5.0:
        return bool(_proxy_state["ok"])
    ok = False
    try:
        parsed = urlparse(YTDLP_PROXY)
        host = parsed.hostname
        port = parsed.port or (1080 if "socks" in (parsed.scheme or "") else 8080)
        if host:
            with socket.create_connection((host, port), timeout=0.4):
                ok = True
    except OSError:
        ok = False
    _proxy_state["at"] = now
    _proxy_state["ok"] = ok
    return ok


def _base_opts() -> dict[str, Any]:
    opts: dict[str, Any] = {
        "quiet": True,
        "no_warnings": True,
        "noprogress": True,
        "noplaylist": True,
        "socket_timeout": 20,
        "retries": 3,
        "fragment_retries": 3,
        "extractor_retries": 2,
        "concurrent_fragment_downloads": 4,
        "windowsfilenames": True,
    }
    opts.update(_youtube_args())
    if _proxy_available():
        opts["proxy"] = YTDLP_PROXY
    if COOKIES_FILE and Path(COOKIES_FILE).is_file():
        opts["cookiefile"] = COOKIES_FILE
    if FFMPEG_PATH:
        opts["ffmpeg_location"] = FFMPEG_PATH
    return opts


def _clean_error(message: str) -> str:
    text = _ANSI.sub("", message)
    text = text.replace("ERROR: ", "").strip()
    text = re.sub(r"\s+", " ", text)
    return text[:280] or "The platform rejected that link."


def _pick_video(info: dict[str, Any]) -> dict[str, Any]:
    entries = info.get("entries")
    if entries:
        for entry in entries:
            if entry:
                return entry
    return info


def fetch_info(url: str) -> dict[str, Any]:
    with yt_dlp.YoutubeDL(_base_opts()) as ydl:
        raw = ydl.extract_info(url, download=False)
    if not raw:
        raise yt_dlp.utils.DownloadError("Could not read that link.")

    info = _pick_video(raw)
    if info.get("is_live") or info.get("live_status") in ("is_live", "is_upcoming"):
        raise yt_dlp.utils.DownloadError("Live streams aren't supported.")

    formats = info.get("formats") or []
    heights: set[int] = set()
    sizes: dict[int, int] = {}
    widths: dict[int, int] = {}
    best_audio_size = max(
        (
            int(fmt.get("filesize") or fmt.get("filesize_approx") or 0)
            for fmt in formats
            if (fmt.get("vcodec") or "none") == "none"
            and (fmt.get("acodec") or "none") != "none"
        ),
        default=0,
    )
    for fmt in formats:
        if (fmt.get("vcodec") or "none") == "none":
            continue
        height = fmt.get("height")
        if not isinstance(height, int) or not (0 < height <= 4320):
            continue
        heights.add(height)
        width = fmt.get("width")
        if isinstance(width, int) and width > 0:
            widths[height] = max(widths.get(height, 0), width)
        size = int(fmt.get("filesize") or fmt.get("filesize_approx") or 0)
        if not size:
            continue
        if (fmt.get("acodec") or "none") == "none":
            size += best_audio_size
        sizes[height] = max(sizes.get(height, 0), size)
    if isinstance(info.get("height"), int) and info["height"] > 0:
        heights.add(info["height"])
        if isinstance(info.get("width"), int) and info["width"] > 0:
            widths.setdefault(info["height"], info["width"])

    options = [
        {"height": height, "width": widths.get(height), "size": sizes.get(height)}
        for height in sorted(heights, reverse=True)
    ]

    if formats:
        has_audio = any((fmt.get("acodec") or "none") != "none" for fmt in formats)
    else:
        has_audio = (info.get("acodec") or "none") != "none"

    return {
        "title": info.get("title") or "Untitled",
        "uploader": info.get("uploader") or info.get("channel") or info.get("creator") or "",
        "thumbnail": info.get("thumbnail") or "",
        "duration": info.get("duration"),
        "extractor": (info.get("extractor_key") or info.get("extractor") or "").lower(),
        "webpage_url": info.get("webpage_url") or url,
        "heights": sorted(heights, reverse=True),
        "options": options,
        "has_audio": has_audio,
    }


def _reject_live(info_dict: dict[str, Any], *, incomplete: bool = False) -> str | None:
    if info_dict.get("is_live"):
        return "Live streams aren't supported."
    return None


def _format_selector(kind: str, height: int | None) -> str:
    if kind == "audio":
        return "ba/b"
    if height:
        return f"bv*[height<={height}]+ba/b[height<={height}]/bv*+ba/b"
    return "bv*+ba/b"


def _download_opts(outdir: Path, kind: str, height: int | None) -> dict[str, Any]:
    opts = _base_opts() | {
        "outtmpl": str(outdir / "%(title).180B [%(id)s].%(ext)s"),
        "merge_output_format": "mp4",
        "match_filter": _reject_live,
        "format": _format_selector(kind, height),
    }
    if kind == "audio":
        opts["postprocessors"] = [
            {
                "key": "FFmpegExtractAudio",
                "preferredcodec": "mp3",
                "preferredquality": "192",
            }
        ]
    return opts


def _snapshot(job: Job) -> dict[str, Any]:
    with _jobs_lock:
        return {
            "id": job.id,
            "status": job.status,
            "stage": job.stage,
            "percent": round(job.percent, 1) if job.percent is not None else None,
            "downloaded": job.downloaded,
            "total": job.total,
            "speed": job.speed,
            "eta": job.eta,
            "filename": job.filename,
            "error": job.error,
        }


def _progress_hook(job: Job):
    def hook(data: dict[str, Any]) -> None:
        status = data.get("status")
        with _jobs_lock:
            job.updated = time.time()
            if status == "downloading":
                job.status = "downloading"
                job.stage = "downloading"
                downloaded = int(data.get("downloaded_bytes") or 0)
                total = data.get("total_bytes") or data.get("total_bytes_estimate")
                if job.expected_bytes is None:
                    expected = 0
                    info = data.get("info_dict") or {}
                    for fmt in info.get("requested_formats") or []:
                        expected += int(fmt.get("filesize") or fmt.get("filesize_approx") or 0)
                    if expected > 0:
                        job.expected_bytes = expected
                if job.expected_bytes:
                    job.total = job.expected_bytes
                    job.downloaded = min(job.expected_bytes, job.done_bytes + downloaded)
                    job.percent = min(100.0, job.downloaded / job.expected_bytes * 100)
                elif total:
                    job.total = int(total)
                    job.downloaded = downloaded
                    job.percent = min(100.0, downloaded / total * 100)
                else:
                    job.downloaded = downloaded
                job.speed = data.get("speed")
                job.eta = data.get("eta")
            elif status == "finished":
                job.done_bytes += int(data.get("total_bytes") or data.get("downloaded_bytes") or 0)
                job.stage = "processing"
                if not job.expected_bytes:
                    job.percent = 100.0

    return hook


def _postprocessor_hook(job: Job):
    def hook(data: dict[str, Any]) -> None:
        status = data.get("status")
        with _jobs_lock:
            job.updated = time.time()
            if status in ("started", "processing"):
                job.status = "processing"
                job.stage = "processing"

    return hook


def _run_job(job: Job) -> None:
    tmpdir = Path(tempfile.mkdtemp(prefix="clippull-"))
    with _jobs_lock:
        job.tmpdir = tmpdir
        job.status = "downloading"
        job.stage = "downloading"
        job.updated = time.time()
    try:
        opts = _download_opts(tmpdir, job.kind, job.height) | {
            "progress_hooks": [_progress_hook(job)],
            "postprocessor_hooks": [_postprocessor_hook(job)],
        }
        with yt_dlp.YoutubeDL(opts) as ydl:
            ydl.download([job.url])

        files = [
            path
            for path in tmpdir.iterdir()
            if path.is_file() and not path.name.endswith((".part", ".ytdl"))
        ]
        if not files:
            raise yt_dlp.utils.DownloadError("Nothing was downloaded.")
        final_file = max(files, key=lambda path: path.stat().st_size)
        with _jobs_lock:
            job.path = final_file
            job.filename = final_file.name
            job.status = "ready"
            job.stage = "ready"
            job.percent = 100.0
            job.speed = None
            job.eta = 0
            job.updated = time.time()
    except Exception as exc:
        with _jobs_lock:
            job.status = "error"
            job.stage = "error"
            job.error = _clean_error(str(exc))
            job.tmpdir = None
            job.updated = time.time()
        shutil.rmtree(tmpdir, ignore_errors=True)
    finally:
        _slots.release()


def run_download(url: str, kind: str, height: int | None) -> tuple[Path, Path]:
    tmpdir = Path(tempfile.mkdtemp(prefix="clippull-"))
    try:
        with yt_dlp.YoutubeDL(_download_opts(tmpdir, kind, height)) as ydl:
            ydl.download([url])

        files = [
            path
            for path in tmpdir.iterdir()
            if path.is_file() and not path.name.endswith((".part", ".ytdl"))
        ]
        if not files:
            raise yt_dlp.utils.DownloadError("Nothing was downloaded.")
        final_file = max(files, key=lambda path: path.stat().st_size)
        return final_file, tmpdir
    except Exception:
        shutil.rmtree(tmpdir, ignore_errors=True)
        raise


def _client_ip(request: Request) -> str:
    forwarded = request.headers.get("cf-connecting-ip") or request.headers.get("x-forwarded-for")
    if forwarded:
        return forwarded.split(",")[0].strip()
    return request.client.host if request.client else "unknown"


def _rate_ok(ip: str) -> bool:
    if RATE_LIMIT_JOBS <= 0:
        return True
    now = time.time()
    with _rate_lock:
        hits = _rate_hits[ip]
        while hits and now - hits[0] > RATE_LIMIT_WINDOW:
            hits.popleft()
        if len(hits) >= RATE_LIMIT_JOBS:
            return False
        hits.append(now)
        return True


@app.get("/api/config")
async def site_config() -> dict[str, Any]:
    return {"ads": _ad_config()}


@app.get("/ads.txt", include_in_schema=False)
async def ads_txt() -> PlainTextResponse:
    if ADS_TXT:
        return PlainTextResponse(ADS_TXT.rstrip() + "\n")
    if ADSENSE_CLIENT:
        publisher = ADSENSE_CLIENT.removeprefix("ca-")
        return PlainTextResponse(f"google.com, {publisher}, DIRECT, f08c47fec0942fa0\n")
    raise HTTPException(status_code=404, detail="No ad network configured.")


@app.get("/api/debug/youtube", include_in_schema=False)
async def debug_youtube(url: str, client: str = "") -> dict[str, Any]:
    opts = _base_opts() | _youtube_args(client)
    try:
        with yt_dlp.YoutubeDL(opts) as ydl:
            info = ydl.extract_info(validate_public_url(url), download=False)
        picked = _pick_video(info)
        return {
            "ok": True,
            "client": client or "default",
            "title": picked.get("title"),
            "formats": len(picked.get("formats") or []),
        }
    except Exception as exc:
        return {
            "ok": False,
            "client": client or "default",
            "error": _clean_error(str(exc)),
        }


@app.get("/api/health")
async def health() -> dict[str, Any]:
    return {
        "ok": True,
        "ffmpeg": FFMPEG_PATH is not None,
        "cookies": bool(COOKIES_FILE and Path(COOKIES_FILE).is_file()),
        "proxy": _proxy_available(),
    }


@app.post("/api/info")
async def info(request: UrlRequest) -> dict[str, Any]:
    try:
        return await asyncio.to_thread(fetch_info, request.url)
    except yt_dlp.utils.YoutubeDLError as exc:
        raise HTTPException(status_code=422, detail=_clean_error(str(exc)))
    except Exception:
        raise HTTPException(status_code=500, detail="Could not read that link.")


@app.post("/api/jobs")
async def create_job(request: DownloadRequest, http_request: Request) -> dict[str, str]:
    if not _rate_ok(_client_ip(http_request)):
        raise HTTPException(status_code=429, detail="Too many downloads. Try again in a few minutes.")

    acquired = await asyncio.to_thread(_slots.acquire, DOWNLOAD_SLOT_TIMEOUT)
    if not acquired:
        raise HTTPException(status_code=429, detail="The server is busy. Try again in a minute.")

    job = Job(
        id=uuid.uuid4().hex[:16],
        url=request.url,
        kind=request.kind,
        height=request.height,
    )
    with _jobs_lock:
        _jobs[job.id] = job
    try:
        threading.Thread(target=_run_job, args=(job,), daemon=True).start()
    except Exception:
        _slots.release()
        with _jobs_lock:
            _jobs.pop(job.id, None)
        raise HTTPException(status_code=500, detail="Could not start the download.")
    return {"id": job.id}


@app.get("/api/jobs/{job_id}")
async def job_state(job_id: str) -> dict[str, Any]:
    with _jobs_lock:
        job = _jobs.get(job_id)
    if not job:
        raise HTTPException(status_code=404, detail="That download expired.")
    return _snapshot(job)


@app.get("/api/jobs/{job_id}/events")
async def job_events(job_id: str) -> StreamingResponse:
    with _jobs_lock:
        job = _jobs.get(job_id)
    if not job:
        raise HTTPException(status_code=404, detail="That download expired.")

    async def stream():
        last = ""
        last_ping = time.monotonic()
        while True:
            snap = _snapshot(job)
            payload = json.dumps(snap)
            if payload != last:
                yield f"data: {payload}\n\n"
                last = payload
            if snap["status"] in ("ready", "error"):
                break
            now = time.monotonic()
            if now - last_ping > 10:
                yield ": ping\n\n"
                last_ping = now
            await asyncio.sleep(0.4)

    return StreamingResponse(
        stream(),
        media_type="text/event-stream",
        headers={
            "Cache-Control": "no-cache",
            "X-Accel-Buffering": "no",
        },
    )


@app.get("/api/jobs/{job_id}/file")
async def job_file(job_id: str) -> FileResponse:
    with _jobs_lock:
        job = _jobs.get(job_id)
        if not job or job.status != "ready" or not job.path or not job.path.is_file():
            raise HTTPException(status_code=404, detail="That file is not ready.")
        deadline = time.time() + DOWNLOAD_GRACE
        if job.cleanup_after is None or deadline < job.cleanup_after:
            job.cleanup_after = deadline
        path = job.path
        filename = job.filename
    media_type = MEDIA_TYPES.get(path.suffix.lower().lstrip("."), "application/octet-stream")
    return FileResponse(path, filename=filename, media_type=media_type)


@app.post("/api/download")
async def download(request: DownloadRequest, background: BackgroundTasks) -> FileResponse:
    acquired = await asyncio.to_thread(_slots.acquire, DOWNLOAD_SLOT_TIMEOUT)
    if not acquired:
        raise HTTPException(status_code=429, detail="The server is busy. Try again in a minute.")

    tmpdir: Path | None = None
    try:
        path, tmpdir = await asyncio.to_thread(
            run_download, request.url, request.kind, request.height
        )
    except yt_dlp.utils.YoutubeDLError as exc:
        raise HTTPException(status_code=422, detail=_clean_error(str(exc)))
    except Exception:
        raise HTTPException(status_code=500, detail="The download failed on the server.")
    finally:
        _slots.release()

    background.add_task(shutil.rmtree, tmpdir, True)
    media_type = MEDIA_TYPES.get(path.suffix.lower().lstrip("."), "application/octet-stream")
    return FileResponse(path, filename=path.name, media_type=media_type)


if FRONTEND_DIR.is_dir():
    app.mount("/", StaticFiles(directory=FRONTEND_DIR, html=True), name="frontend")


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("main:app", host="0.0.0.0", port=int(os.getenv("PORT", "8000")))
