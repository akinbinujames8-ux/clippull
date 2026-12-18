# Ad snippets

Drop the code from your ad network here, then point the matching environment
variables at the files.

| File | Variable | Rendered |
|---|---|---|
| `top.html` | `AD_TOP_FILE` | Banner under the platform chips, inside a sandboxed iframe |
| `bottom.html` | `AD_BOTTOM_FILE` | Banner above the footer, inside a sandboxed iframe |
| `global.html` | `AD_GLOBAL_FILE` | Injected once into the page (social bar, popunder, vignette) |

Optional sizing:

- `AD_TOP_HEIGHT` (default 100)
- `AD_BOTTOM_HEIGHT` (default 100)

Paths are relative to the repo root. Start from the `.example.html` files:

```bash
cp ads/top.example.html ads/top.html
cp ads/bottom.example.html ads/bottom.html
cp ads/global.example.html ads/global.html
```

Then:

```bash
export AD_PROVIDER=snippet
export AD_TOP_FILE=ads/top.html
export AD_BOTTOM_FILE=ads/bottom.html
export AD_GLOBAL_FILE=ads/global.html
```

Notes:

- Banner snippets run in a sandboxed iframe, so they cannot read the page or
  its storage. Global snippets run top-level because networks like Adsterra
  Social Bar and popunders require it — only use code from a network you trust.
- Popunders, redirects, and push prompts are the usual reason a downloader
  gets flagged as malware by browsers and users. Banners plus one social bar
  are the safer mix.
- These networks change their domains and snippet formats regularly; use the
  exact code from your dashboard, not the examples.
- `ADS_TXT` can hold a full custom `ads.txt` body if your network asks for one.
