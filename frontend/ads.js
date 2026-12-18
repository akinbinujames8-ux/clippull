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

  if (!ads || !ads.enabled) return;

  if (ads.provider === "adsense") {
    initAdsense(ads);
  } else if (ads.provider === "snippet") {
    initSnippets(ads);
  }

  function initAdsense(config) {
    if (!config.client) return;

    const slots = [
      ["ad-top", config.slots?.top],
      ["ad-bottom", config.slots?.bottom],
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
    script.src = `https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js?client=${encodeURIComponent(config.client)}`;
    script.onerror = hideAll;
    document.head.append(script);

    for (const [id, slot] of slots) {
      const container = document.getElementById(id);
      const body = container?.querySelector(".ad-body");
      if (!body) continue;

      const ins = document.createElement("ins");
      ins.className = "adsbygoogle";
      ins.style.display = "block";
      ins.dataset.adClient = config.client;
      ins.dataset.adSlot = String(slot);
      ins.dataset.adFormat = "auto";
      ins.dataset.fullWidthResponsive = "true";
      body.replaceChildren(ins);
      container.hidden = false;
      (window.adsbygoogle = window.adsbygoogle || []).push({});
    }
  }

  function initSnippets(config) {
    const placements = [
      ["ad-top", config.top],
      ["ad-bottom", config.bottom],
    ];

    for (const [id, placement] of placements) {
      if (!placement?.html) continue;
      const container = document.getElementById(id);
      const body = container?.querySelector(".ad-body");
      if (!body) continue;

      const frame = document.createElement("iframe");
      frame.className = "ad-frame";
      frame.title = "Advertisement";
      frame.loading = "lazy";
      frame.setAttribute("scrolling", "no");
      frame.setAttribute(
        "sandbox",
        "allow-scripts allow-popups allow-popups-to-escape-sandbox allow-forms allow-top-navigation-by-user-activation",
      );
      frame.style.height = `${placement.height || 100}px`;
      frame.srcdoc = placement.html;
      body.replaceChildren(frame);
      container.hidden = false;
    }

    if (config.global) injectGlobal(config.global);
  }

  function injectGlobal(html) {
    const parsed = new DOMParser().parseFromString(html, "text/html");
    for (const node of [...parsed.body.childNodes]) {
      if (node.nodeType === Node.ELEMENT_NODE && node.tagName === "SCRIPT") {
        const script = document.createElement("script");
        for (const attr of node.attributes) {
          script.setAttribute(attr.name, attr.value);
        }
        script.text = node.textContent;
        document.body.append(script);
      } else {
        document.body.append(document.importNode(node, true));
      }
    }
  }
})();
