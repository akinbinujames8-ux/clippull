(async function () {
  let ads;
  try {
    const response = await fetch("/api/config", { cache: "no-store" });
    if (!response.ok) return;
    const config = await response.json();
    ads = config.ads;
  } catch {
    return;
  }

  if (!ads || !ads.enabled || ads.provider !== "adsense" || !ads.client) return;

  const slots = [
    ["ad-top", ads.slots?.top],
    ["ad-bottom", ads.slots?.bottom],
  ].filter(([, slot]) => Boolean(slot));

  if (!slots.length) return;

  const hideAll = () => {
    for (const [id] of slots) {
      const container = document.getElementById(id);
      if (container) container.hidden = true;
    }
  };

  const script = document.createElement("script");
  script.async = true;
  script.crossOrigin = "anonymous";
  script.src = `https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js?client=${encodeURIComponent(ads.client)}`;
  script.onerror = hideAll;
  document.head.append(script);

  for (const [id, slot] of slots) {
    const container = document.getElementById(id);
    const body = container?.querySelector(".ad-body");
    if (!body) continue;

    const ins = document.createElement("ins");
    ins.className = "adsbygoogle";
    ins.style.display = "block";
    ins.dataset.adClient = ads.client;
    ins.dataset.adSlot = String(slot);
    ins.dataset.adFormat = "auto";
    ins.dataset.fullWidthResponsive = "true";
    body.replaceChildren(ins);
    container.hidden = false;
    (window.adsbygoogle = window.adsbygoogle || []).push({});
  }
})();
