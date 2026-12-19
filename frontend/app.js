const form = document.getElementById("url-form");
const input = document.getElementById("url-input");
const pasteBtn = document.getElementById("paste-btn");
const fetchBtn = document.getElementById("fetch-btn");
const result = document.getElementById("result");
const thumb = document.getElementById("thumb");
const duration = document.getElementById("duration");
const source = document.getElementById("source");
const title = document.getElementById("title");
const uploader = document.getElementById("uploader");
const quality = document.getElementById("quality");
const downloadBtn = document.getElementById("download-btn");
const status = document.getElementById("status");
const errorBox = document.getElementById("error");
const progress = document.getElementById("progress");
const progressBar = document.getElementById("progress-bar");
const progressText = document.getElementById("progress-text");
const hdNote = document.getElementById("hd-note");

const nativeBridge = window.Clippull || null;
const nativeAds =
  nativeBridge && typeof nativeBridge.requestRewarded === "function" ? nativeBridge : null;
const HD_MIN_HEIGHT = 1080;

let currentUrl = null;
let infoController = null;
let activeSource = null;
let hdAvailable = false;

function extractUrl(text) {
  const match = text.match(/https?:\/\/[^\s<>"']+/i);
  if (!match) return text.trim();
  return match[0].replace(/[),.;!?]+$/, "");
}

function formatBytes(bytes) {
  if (!Number.isFinite(bytes) || bytes <= 0) return "";
  const mb = bytes / (1024 * 1024);
  if (mb >= 1024) return `${(mb / 1024).toFixed(1)} GB`;
  if (mb >= 10) return `${Math.round(mb)} MB`;
  return `${mb.toFixed(1)} MB`;
}

function formatDuration(seconds) {
  if (!Number.isFinite(seconds) || seconds <= 0) return "";
  const total = Math.round(seconds);
  const hours = Math.floor(total / 3600);
  const minutes = Math.floor((total % 3600) / 60);
  const secs = total % 60;
  const pad = (value) => String(value).padStart(2, "0");
  return hours > 0 ? `${hours}:${pad(minutes)}:${pad(secs)}` : `${minutes}:${pad(secs)}`;
}

function showError(message) {
  errorBox.textContent = message;
  errorBox.hidden = false;
}

function hideError() {
  errorBox.hidden = true;
  errorBox.textContent = "";
}

function setStatus(message, ok = false) {
  status.textContent = message;
  status.classList.toggle("ok", ok);
}

async function readError(response) {
  try {
    const data = await response.json();
    if (typeof data.detail === "string") return data.detail;
    if (Array.isArray(data.detail) && data.detail[0]?.msg) return data.detail[0].msg;
  } catch {
    /* not JSON */
  }
  return `Request failed (${response.status})`;
}

function formatSpeed(bytesPerSecond) {
  if (!Number.isFinite(bytesPerSecond) || bytesPerSecond <= 0) return "";
  const mb = bytesPerSecond / (1024 * 1024);
  return mb >= 1 ? `${mb.toFixed(1)} MB/s` : `${Math.round(bytesPerSecond / 1024)} KB/s`;
}

function formatEta(seconds) {
  if (!Number.isFinite(seconds) || seconds <= 0) return "";
  const total = Math.round(seconds);
  const minutes = Math.floor(total / 60);
  const secs = total % 60;
  return minutes > 0 ? `${minutes}m ${String(secs).padStart(2, "0")}s` : `${secs}s`;
}

function showProgress(percent, text) {
  progress.hidden = false;
  const value = Math.max(0, Math.min(100, Number(percent) || 0));
  progressBar.style.width = `${value}%`;
  progress
    .querySelector(".progress-track")
    .setAttribute("aria-valuenow", String(Math.round(value)));
  progressText.textContent = text;
}

function hideProgress() {
  progress.hidden = true;
  progressBar.style.width = "0%";
  progressText.textContent = "";
}

function describeJob(job) {
  if (job.status === "queued") return "queued…";
  if (job.status === "processing") return "merging video and audio…";
  if (job.status === "ready") return "ready";
  const bits = [];
  if (job.percent != null) bits.push(`${Math.round(job.percent)}%`);
  if (job.total && job.downloaded) {
    bits.push(`${formatBytes(job.downloaded)} / ${formatBytes(job.total)}`);
  }
  const speed = formatSpeed(job.speed);
  if (speed) bits.push(speed);
  const eta = formatEta(job.eta);
  if (eta) bits.push(`${eta} left`);
  return bits.join(" · ") || "downloading…";
}

function renderResult(data, url) {
  currentUrl = url;
  title.textContent = data.title || "Untitled";
  uploader.textContent = data.uploader || "";
  uploader.hidden = !data.uploader;

  const label = data.extractor ? data.extractor.replace(/_/g, " ") : "video";
  source.textContent = label;

  if (data.thumbnail) {
    thumb.src = data.thumbnail;
    thumb.alt = data.title || "";
  } else {
    thumb.removeAttribute("src");
    thumb.alt = "";
  }

  duration.textContent = formatDuration(data.duration);

  quality.replaceChildren();
  const options =
    Array.isArray(data.options) && data.options.length
      ? data.options
      : (Array.isArray(data.heights) ? data.heights : []).map((height) => ({ height, size: null }));
  hdAvailable = options.some((option) => Number(option.height) >= HD_MIN_HEIGHT);
  const gatedBest = Boolean(nativeAds && hdAvailable);
  const videoLabel = options.length ? "Best quality (video)" : "Best available (video)";
  quality.append(new Option(`${videoLabel}${gatedBest ? " · HD ad" : ""}`, "best"));
  for (const option of options) {
    const size = formatBytes(option.size);
    const label = option.width ? `${option.width}×${option.height}` : `${option.height}p`;
    const gated = Boolean(nativeAds && Number(option.height) >= HD_MIN_HEIGHT);
    quality.append(
      new Option(
        `${label} video${size ? ` · ~${size}` : ""}${gated ? " · HD ad" : ""}`,
        String(option.height),
      ),
    );
  }
  if (data.has_audio) {
    quality.append(new Option("Audio only (MP3)", "audio"));
  }
  hdNote.hidden = !gatedBest;

  setStatus("");
  result.hidden = false;
  result.scrollIntoView({ behavior: "smooth", block: "nearest" });
}

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  hideError();

  const url = extractUrl(input.value);
  if (!url) return;
  input.value = url;

  if (infoController) infoController.abort();
  infoController = new AbortController();

  fetchBtn.disabled = true;
  fetchBtn.textContent = "fetching…";
  result.hidden = true;

  try {
    const response = await fetch("/api/info", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ url }),
      signal: infoController.signal,
    });
    if (!response.ok) throw new Error(await readError(response));
    const data = await response.json();
    renderResult(data, url);
  } catch (error) {
    if (error.name !== "AbortError") showError(error.message || "Could not read that link.");
  } finally {
    fetchBtn.disabled = false;
    fetchBtn.textContent = "fetch";
  }
});

if (nativeBridge && typeof nativeBridge.pasteFromClipboard === "function") {
  pasteBtn.hidden = false;
  pasteBtn.addEventListener("click", () => {
    window.__clippullPaste = (text) => {
      window.__clippullPaste = undefined;
      const value = extractUrl(String(text || ""));
      if (!value) {
        showError("Your clipboard is empty or doesn't contain a link.");
        return;
      }
      hideError();
      input.value = value;
      input.focus();
    };
    try {
      nativeBridge.pasteFromClipboard();
    } catch {
      window.__clippullPaste = undefined;
      showError("Clipboard access was blocked. Paste the link manually.");
    }
  });
} else if (navigator.clipboard?.readText) {
  pasteBtn.hidden = false;
  pasteBtn.addEventListener("click", async () => {
    try {
      const text = await navigator.clipboard.readText();
      if (text) {
        input.value = extractUrl(text);
        input.focus();
      }
    } catch {
      showError("Clipboard access was blocked. Paste the link manually.");
    }
  });
}

downloadBtn.addEventListener("click", async () => {
  if (!currentUrl) return;
  hideError();
  setStatus("");
  hideProgress();

  const choice = quality.value;
  const payload = { url: currentUrl, kind: choice === "audio" ? "audio" : "video" };
  if (choice !== "audio" && choice !== "best") payload.height = Number(choice);

  const wantsHd =
    nativeAds &&
    payload.kind === "video" &&
    (Number(payload.height) >= HD_MIN_HEIGHT || (choice === "best" && hdAvailable));
  if (wantsHd) {
    downloadBtn.disabled = true;
    downloadBtn.textContent = "HD ad…";
    setStatus("HD unlocks after a short ad…");
    const rewarded = await requestRewardedAd();
    finishDownload();
    if (!rewarded) {
      setStatus("HD ad was not finished. Pick a lower quality or try again.");
      return;
    }
  }

  downloadBtn.disabled = true;
  downloadBtn.textContent = "starting…";
  setStatus("asking the platform for the file…");

  try {
    const response = await fetch("/api/jobs", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload),
    });
    if (!response.ok) throw new Error(await readError(response));
    const data = await response.json();
    watchJob(data.id);
  } catch (error) {
    finishDownload();
    showError(error.message || "The download failed.");
  }
});

function watchJob(id) {
  if (activeSource) activeSource.close();
  const source = new EventSource(`/api/jobs/${id}/events`);
  activeSource = source;
  downloadBtn.textContent = "downloading…";
  showProgress(0, "queued…");

  source.onmessage = (event) => {
    let job;
    try {
      job = JSON.parse(event.data);
    } catch {
      return;
    }

    if (job.status === "error") {
      closeSource();
      hideProgress();
      finishDownload();
      showError(job.error || "The download failed.");
      return;
    }

    if (job.status === "ready") {
      closeSource();
      showProgress(100, "saved");
      finishDownload();
      setStatus(`saved ${job.filename || "file"}`, true);
      triggerFile(id, job.filename);
      return;
    }

    showProgress(job.percent ?? 0, describeJob(job));
  };

  source.onerror = () => {
    closeSource();
    hideProgress();
    finishDownload();
    showError("Lost the progress connection. The server may have restarted.");
  };
}

function closeSource() {
  if (activeSource) {
    activeSource.close();
    activeSource = null;
  }
}

function finishDownload() {
  downloadBtn.disabled = false;
  downloadBtn.textContent = "download";
}

function requestRewardedAd() {
  return new Promise((resolve) => {
    if (!nativeAds) {
      resolve(true);
      return;
    }
    let settled = false;
    const finish = (rewarded) => {
      if (settled) return;
      settled = true;
      window.__clippullReward = undefined;
      resolve(Boolean(rewarded));
    };
    window.__clippullReward = finish;
    try {
      nativeAds.requestRewarded();
    } catch {
      finish(false);
    }
  });
}

function triggerFile(id, filename) {
  const href = new URL(`/api/jobs/${id}/file`, window.location.href).href;
  if (nativeBridge && typeof nativeBridge.downloadFile === "function") {
    try {
      nativeBridge.downloadFile(href, filename || "");
      return;
    } catch {
      /* fall back to the browser download link */
    }
  }
  const anchor = document.createElement("a");
  anchor.href = href;
  anchor.rel = "noopener";
  document.body.append(anchor);
  anchor.click();
  anchor.remove();
}
