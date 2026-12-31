import html as html_lib
import json
import mimetypes
import os
import re
import threading
import urllib.parse
import certifi
import requests
import yt_dlp

os.environ["SSL_CERT_FILE"] = certifi.where()
os.environ["REQUESTS_CA_BUNDLE"] = certifi.where()

_JS_EVAL_LOCK = threading.Lock()
_DEFAULT_JS_EVALUATOR = None
_THREAD_JS_EVALUATOR = threading.local()

_YT_CLIENT_PROFILES = [
    {"youtube": {"player_client": ["tv_samsung"]}},
    {"youtube": {"player_client": ["visionos"]}},
    {"youtube": {"player_client": ["tv"]}},
    {"youtube": {"player_client": ["tv_downgraded"]}},
    {"youtube": {"player_client": ["ios_producer"]}},
    {},
    {"youtube": {"player_client": ["web_safari"]}},
    {"youtube": {"player_client": ["web_embedded"]}},
    {"youtube": {"player_client": ["mweb"]}},
    {"youtube": {"player_client": ["android_vr"]}},
    {"youtube": {"player_client": ["android"]}},
    {"youtube": {"player_client": ["ios"]}},
]


def _get_active_js_evaluator():
    ev = getattr(_THREAD_JS_EVALUATOR, "fn", None)
    if ev is not None:
        return ev
    return _DEFAULT_JS_EVALUATOR


def _get_active_http_fetcher():
    return getattr(_THREAD_JS_EVALUATOR, "http_fn", None)


def _set_active_js_evaluator(bridge_obj):
    global _DEFAULT_JS_EVALUATOR
    prev_thread = getattr(_THREAD_JS_EVALUATOR, "fn", None)
    prev_http = getattr(_THREAD_JS_EVALUATOR, "http_fn", None)
    with _JS_EVAL_LOCK:
        prev_default = _DEFAULT_JS_EVALUATOR
        fn = None
        http_fn = None
        if bridge_obj is not None:
            if hasattr(bridge_obj, "evalJs"):
                fn = bridge_obj.evalJs
            if hasattr(bridge_obj, "fetchText"):
                http_fn = bridge_obj.fetchText
        _THREAD_JS_EVALUATOR.fn = fn
        _THREAD_JS_EVALUATOR.http_fn = http_fn
        if fn is not None:
            _DEFAULT_JS_EVALUATOR = fn
    return prev_thread, prev_default, prev_http


def _restore_active_js_evaluator(prev_state):
    global _DEFAULT_JS_EVALUATOR
    prev_thread, prev_default, prev_http = prev_state
    _THREAD_JS_EVALUATOR.fn = prev_thread
    _THREAD_JS_EVALUATOR.http_fn = prev_http
    with _JS_EVAL_LOCK:
        _DEFAULT_JS_EVALUATOR = prev_default


try:
    from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP
    from yt_dlp.extractor.youtube.jsc.provider import (
        JsChallengeProviderError,
        register_preference,
        register_provider,
    )

    @register_provider
    class AndroidWebV8JCP(EJSBaseJCP):
        PROVIDER_NAME = "android_v8"
        JS_RUNTIME_NAME = "android_v8"

        @property
        def runtime_info(self):
            return None

        def is_available(self, /) -> bool:
            return _get_active_js_evaluator() is not None and self._available

        def _run_js_runtime(self, stdin: str, /) -> str:
            evaluator = _get_active_js_evaluator()
            if evaluator is None:
                raise JsChallengeProviderError("Android V8 JS evaluator is not attached")
            try:
                out = evaluator(stdin)
                return str(out or "").strip()
            except Exception as exc:
                raise JsChallengeProviderError(f"Android V8 JS eval failed: {exc}") from exc

    @register_preference(AndroidWebV8JCP)
    def _android_v8_preference(provider, requests) -> int:
        return 950
except Exception:
    pass


def _safe_filename(title: str) -> str:
    safe = "".join(c if c.isalnum() or c in ("-", "_", ".") else "_" for c in (title or "")).strip("_")
    return (safe or "workkit_media")[:60]


def _is_youtube_url(url: str) -> bool:
    low = (url or "").lower()
    return "youtube.com/" in low or "youtu.be/" in low or "youtube-nocookie.com/" in low


_MISSAV_HOST_SUFFIXES = (
    "missav.ws",
    "missav.com",
    "missav.ai",
    "missav.live",
    "missav.to",
    "missav123.com",
    "missav789.com",
    "123av.com",
    "123av.ws",
    "njav.tv",
    "supjav.com",
)

_DEFAULT_BROWSER_UA = (
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
)


def _is_missav_url(url: str) -> bool:
    try:
        host = (urllib.parse.urlparse(url or "").hostname or "").lower()
        return any(host == dom or host.endswith("." + dom) for dom in _MISSAV_HOST_SUFFIXES)
    except Exception:
        return False


def _origin_from_url(url: str) -> str:
    try:
        p = urllib.parse.urlparse(url)
        if p.scheme and p.netloc:
            return f"{p.scheme}://{p.netloc}"
    except Exception:
        pass
    return ""


def _read_js_quoted_string(src: str, start_idx: int):
    if start_idx >= len(src) or src[start_idx] not in ("'", '"'):
        return None, start_idx
    quote = src[start_idx]
    out = []
    i = start_idx + 1
    n = len(src)
    while i < n:
        ch = src[i]
        if ch == "\\":
            if i + 1 < n:
                nxt = src[i + 1]
                if nxt == "n":
                    out.append("\n")
                elif nxt == "r":
                    out.append("\r")
                elif nxt == "t":
                    out.append("\t")
                else:
                    out.append(nxt)
                i += 2
                continue
        if ch == quote:
            return "".join(out), i + 1
        out.append(ch)
        i += 1
    return None, start_idx


def _encode_base_n(num: int, base: int) -> str:
    alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
    if num == 0:
        return "0"
    if base < 2 or base > len(alphabet):
        return str(num)
    digits = []
    val = num
    while val > 0:
        digits.append(alphabet[val % base])
        val //= base
    return "".join(reversed(digits))


def _unpack_dean_edwards(raw_html: str) -> str:
    if not raw_html or "function" not in raw_html:
        return ""
    unpacked_chunks = []
    for match in re.finditer(r"eval\s*\(\s*function\s*\(\s*p\s*,\s*a\s*,\s*c\s*,\s*k\s*,\s*e\s*,", raw_html):
        pos = match.end()
        body_start = raw_html.find("}(", pos)
        if body_start < 0 or body_start - pos > 3200:
            continue
        cursor = body_start + 2
        while cursor < len(raw_html) and raw_html[cursor].isspace():
            cursor += 1
        p_str, cursor = _read_js_quoted_string(raw_html, cursor)
        if p_str is None:
            continue
        rest = raw_html[cursor : cursor + 180000]
        m_args = re.match(r"\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*(['\"])", rest)
        if not m_args:
            continue
        base_a = int(m_args.group(1))
        count_c = int(m_args.group(2))
        k_quote_idx = cursor + m_args.start(3)
        k_str, _ = _read_js_quoted_string(raw_html, k_quote_idx)
        if k_str is None:
            continue
        keys = k_str.split("|")
        symtab = {}
        for idx in range(min(count_c, max(len(keys), count_c))):
            token = _encode_base_n(idx, base_a)
            symtab[token] = keys[idx] if (idx < len(keys) and keys[idx]) else token
        decoded = re.sub(r"\b[0-9A-Za-z]+\b", lambda m: symtab.get(m.group(0), m.group(0)), p_str)
        if decoded:
            unpacked_chunks.append(decoded)
    return "\n".join(unpacked_chunks)


def _is_cloudflare_challenge(html_text: str, status_code: int = 200) -> bool:
    low = (html_text or "").lower()
    if any(
        marker in low
        for marker in (
            "just a moment...",
            "tunggu sebentar...",
            "attention required",
            "one more step",
            "cf-turnstile",
            "challenges.cloudflare.com",
            "challenge-running",
            "cdn-cgi/challenge-platform",
            "_cf_chl_opt",
            "enable javascript and cookies",
        )
    ):
        return True
    if status_code in (403, 429, 503) and ("cloudflare" in low or "cf-ray" in low or "__cf_chl" in low):
        return True
    return False


def _parse_iso_duration_sec(raw_dur) -> float:
    if isinstance(raw_dur, (int, float)) and raw_dur > 0:
        return float(raw_dur)
    s = str(raw_dur or "").strip()
    if not s:
        return 0.0
    if s.isdigit():
        return float(int(s))
    m = re.match(r"^PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?$", s, re.IGNORECASE)
    if m:
        h = int(m.group(1) or 0)
        mn = int(m.group(2) or 0)
        sec = float(m.group(3) or 0)
        return float(h * 3600 + mn * 60 + sec)
    return 0.0


def _infer_height_from_url_or_name(text: str) -> int:
    low = (text or "").lower()
    m_res = re.search(r"(\d{3,4})x(\d{3,4})", low)
    if m_res:
        return int(m_res.group(2))
    for h in (2160, 1440, 1080, 720, 480, 360, 240, 144):
        if f"{h}p" in low or f"/{h}/" in low or f"_{h}." in low:
            return h
    if "source1280" in low or "1280" in low:
        return 720
    if "source842" in low or "842" in low:
        return 480
    return 720


def _http_get_text(target_url: str, headers: dict, timeout_sec: int = 12):
    try:
        resp = requests.get(target_url, headers=headers, timeout=timeout_sec, allow_redirects=True)
        if resp.status_code < 400 and resp.text:
            return resp.url or target_url, resp.text
    except Exception:
        pass

    http_fetcher = _get_active_http_fetcher()
    if http_fetcher is not None:
        try:
            raw = http_fetcher(target_url, json.dumps(headers or {}))
            if raw:
                parsed = json.loads(str(raw))
                if parsed.get("ok") and parsed.get("body"):
                    return parsed.get("finalUrl") or target_url, parsed.get("body")
        except Exception:
            pass
    return None, ""


def _fetch_m3u8_variants(m3u8_url: str, headers: dict):
    try:
        final_url, text = _http_get_text(m3u8_url, headers, timeout_sec=12)
        if not text or "#EXTM3U" not in text:
            return None, 0.0
        lines = [ln.strip() for ln in text.splitlines() if ln.strip()]

        variants = []
        pending_attrs = None
        for ln in lines:
            if ln.startswith("#EXT-X-STREAM-INF:"):
                pending_attrs = ln[len("#EXT-X-STREAM-INF:") :]
                continue
            if ln.startswith("#"):
                continue
            if pending_attrs is not None:
                v_url = urllib.parse.urljoin(final_url, ln)
                bw_m = re.search(r"BANDWIDTH=(\d+)", pending_attrs)
                res_m = re.search(r"RESOLUTION=(\d+)x(\d+)", pending_attrs)
                bw = int(bw_m.group(1)) if bw_m else 0
                h = int(res_m.group(2)) if res_m else _infer_height_from_url_or_name(v_url)
                variants.append({
                    "url": v_url,
                    "height": h,
                    "bandwidth": bw,
                    "tbr": round(bw / 1000.0, 1) if bw > 0 else 0,
                })
                pending_attrs = None

        duration_sec = 0.0
        if not variants:
            # Media playlist directly
            for m_inf in re.finditer(r"#EXTINF:([\d.]+)", text):
                duration_sec += float(m_inf.group(1))
            variants.append({
                "url": final_url,
                "height": _infer_height_from_url_or_name(final_url),
                "bandwidth": 0,
                "tbr": 0,
            })
        else:
            variants.sort(key=lambda v: (v["height"], v["bandwidth"]), reverse=True)
            # Probe the first/lowest variant once for exact duration if needed
            try:
                probe_target = variants[-1]["url"]
                _, v_text = _http_get_text(probe_target, headers, timeout_sec=8)
                if v_text and "#EXTINF:" in v_text:
                    for m_inf in re.finditer(r"#EXTINF:([\d.]+)", v_text):
                        duration_sec += float(m_inf.group(1))
            except Exception:
                pass

        return variants, duration_sec
    except Exception:
        return None, 0.0


def _extract_missav_info(url: str, web_ctx: dict = None):
    ctx = web_ctx or {}
    if ctx.get("cancelled"):
        return None, "CANCELLED", "Verifikasi Cloudflare dibatalkan oleh pengguna"
    if ctx.get("isChallenge"):
        return None, "NEED_WEBVIEW", "Verifikasi Cloudflare belum selesai. Silakan coba lagi."

    page_url = ctx.get("finalUrl") or url
    origin = _origin_from_url(page_url) or _origin_from_url(url) or "https://missav.ws"
    ua = ctx.get("userAgent") or _DEFAULT_BROWSER_UA
    cookies = ctx.get("cookies") or ""
    intercepted = ctx.get("interceptedUrls") or []

    headers = {
        "User-Agent": ua,
        "Referer": origin + "/",
        "Origin": origin,
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language": "en-US,en;q=0.9,id;q=0.8",
    }
    if cookies:
        headers["Cookie"] = cookies

    raw_html = ctx.get("html") or ""
    if not raw_html and not intercepted:
        try:
            resp = requests.get(page_url, headers=headers, timeout=12, allow_redirects=True)
            if _is_cloudflare_challenge(resp.text, resp.status_code) or resp.status_code in (403, 503):
                return None, "NEED_WEBVIEW", "Cloudflare verification required"
            if resp.status_code >= 400:
                return None, "HTTP_ERROR", f"HTTP {resp.status_code}"
            raw_html = resp.text
            page_url = resp.url or page_url
            origin = _origin_from_url(page_url) or origin
            headers["Referer"] = origin + "/"
            headers["Origin"] = origin
        except Exception as exc:
            return None, "FETCH_ERROR", str(exc)

    if raw_html and _is_cloudflare_challenge(raw_html, 200):
        return None, "NEED_WEBVIEW", "Cloudflare challenge active"

    # Extract title
    title = ""
    for pat in (
        r'<meta[^>]+property=["\']og:title["\'][^>]+content=["\']([^"\']+)["\']',
        r'<meta[^>]+content=["\']([^"\']+)["\'][^>]+property=["\']og:title["\']',
        r"<title>(.*?)</title>",
    ):
        m_t = re.search(pat, raw_html, re.IGNORECASE | re.DOTALL)
        if m_t:
            title = html_lib.unescape(m_t.group(1)).strip()
            break
    if not title:
        title = ctx.get("title") or urllib.parse.urlparse(page_url).path.strip("/").split("/")[-1] or "MissAV Video"
    title = re.sub(r"\s*[-|]\s*(?:MissAV|123AV).*$", "", title, flags=re.IGNORECASE).strip()

    # Extract duration from HTML metadata if available
    duration_sec = 0.0
    for d_pat in (
        r'<meta[^>]+property=["\']video:duration["\'][^>]+content=["\']([^"\']+)["\']',
        r'"duration"\s*:\s*"([^"]+)"',
        r'"duration"\s*:\s*(\d+(?:\.\d+)?)',
    ):
        m_d = re.search(d_pat, raw_html, re.IGNORECASE)
        if m_d:
            parsed_d = _parse_iso_duration_sec(m_d.group(1))
            if parsed_d > 0:
                duration_sec = parsed_d
                break

    unpacked = _unpack_dean_edwards(raw_html)
    corpus = (
        f"{unpacked}\n{raw_html}"
        .replace("\\/", "/")
        .replace("\\u002f", "/")
        .replace("\\u002F", "/")
        .replace("\\x2f", "/")
        .replace("\\x2F", "/")
    )

    candidate_m3u8s = []
    seen_m3u8 = set()

    def _add_m3u8(cand_u: str):
        if not cand_u:
            return
        clean_u = cand_u.strip().rstrip("\\'\",;)")
        if clean_u.startswith("//"):
            clean_u = "https:" + clean_u
        if not clean_u.startswith("http"):
            return
        if ".m3u8" not in clean_u.lower() or clean_u in seen_m3u8:
            return
        seen_m3u8.add(clean_u)
        candidate_m3u8s.append(clean_u)

    # 1. Prioritize playlist.m3u8 intercepted from real WebView network traffic / JS hooks
    for u in intercepted:
        if "playlist.m3u8" in u.lower():
            _add_m3u8(u)
    for u in intercepted:
        _add_m3u8(u)

    # 2. Extract explicit .m3u8 URLs (including protocol-relative) from unpacked JS and HTML
    m3u8_matches = re.findall(r'(?:https?:)?//[^\s"\'<>\\]+\.m3u8[^\s"\'<>\\]*', corpus, re.IGNORECASE)
    for m_u in m3u8_matches:
        if "playlist.m3u8" in m_u.lower() or "surrit.com" in m_u.lower() or "nineyu.com" in m_u.lower():
            _add_m3u8(m_u)
    for m_u in m3u8_matches:
        _add_m3u8(m_u)

    # 3. Extract UUIDs from unpacked player JS / surrit hints as fallback
    uuid_source = unpacked if unpacked else corpus
    uuid_matches = re.findall(r"\b([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\b", uuid_source, re.IGNORECASE)
    for uid in uuid_matches[:4]:
        _add_m3u8(f"https://surrit.com/{uid}/playlist.m3u8")
        _add_m3u8(f"https://nineyu.com/{uid}/playlist.m3u8")

    if not candidate_m3u8s:
        return None, "NO_STREAM", "Stream HLS (.m3u8) tidak ditemukan pada halaman ini"

    media_headers = {
        "User-Agent": ua,
        "Referer": origin + "/",
        "Origin": origin,
    }
    if cookies:
        media_headers["Cookie"] = cookies

    resolved_variants = []
    chosen_master = candidate_m3u8s[0]
    for m3u8_cand in candidate_m3u8s:
        variants, parsed_dur = _fetch_m3u8_variants(m3u8_cand, media_headers)
        if variants:
            resolved_variants = variants
            chosen_master = m3u8_cand
            if duration_sec <= 0 and parsed_dur > 0:
                duration_sec = parsed_dur
            break

    if not resolved_variants:
        # Still offer the direct m3u8 candidate so native downloader can try with full WebView cookies
        resolved_variants = [
            {
                "url": chosen_master,
                "height": _infer_height_from_url_or_name(chosen_master),
                "bandwidth": 0,
                "tbr": 0,
            }
        ]

    formats = []
    seen_heights = set()
    for v in resolved_variants:
        h = int(v.get("height") or 720)
        if h in seen_heights:
            continue
        seen_heights.add(h)
        v_url = v["url"]
        formats.append({
            "format_id": f"hls_url::{v_url}",
            "url": v_url,
            "protocol": "m3u8_native",
            "ext": "mp4",
            "height": h,
            "vcodec": "avc1",
            "acodec": "mp4a",
            "tbr": v.get("tbr") or None,
            "http_headers": media_headers,
        })

    # Also add an Audio Only format pointing at the lightest variant so MP3/M4A extraction is fast
    lightest = resolved_variants[-1]
    formats.append({
        "format_id": f"hls_audio::{lightest['url']}",
        "url": lightest["url"],
        "protocol": "m3u8_native",
        "ext": "m4a",
        "height": None,
        "vcodec": "none",
        "acodec": "mp4a",
        "abr": 128,
        "tbr": 128,
        "http_headers": media_headers,
    })

    vid_id = urllib.parse.urlparse(page_url).path.strip("/").split("/")[-1] or "missav"
    return {
        "id": vid_id,
        "title": title,
        "uploader": urllib.parse.urlparse(page_url).hostname or "MissAV",
        "extractor_key": "MissAV",
        "ext": "mp4",
        "duration": duration_sec if duration_sec > 0 else None,
        "formats": formats,
        "http_headers": media_headers,
        "master_m3u8": chosen_master,
    }, "OK", ""


def _max_height_from_quality(quality: str) -> int:
    q = (quality or "").lower()
    if "2160" in q or "4k" in q:
        return 2160
    if "1440" in q:
        return 1440
    if "720" in q:
        return 720
    if "480" in q:
        return 480
    if "360" in q:
        return 360
    if "240" in q:
        return 240
    if "144" in q:
        return 144
    return 1080


def _parse_audio_quality_target(quality: str):
    q = (quality or "").lower()
    m_abr = re.search(r"(\d{2,3})\s*(?:kbps|k)?\b", q)
    target_abr = int(m_abr.group(1)) if m_abr else None
    if target_abr is not None and (target_abr < 16 or target_abr > 512):
        target_abr = None
    target_ext = None
    for ext in ("m4a", "webm", "opus", "ogg", "mp3", "aac"):
        if ext in q:
            target_ext = ext
            break
    if "tinggi" in q or "high" in q or "best" in q:
        if target_abr is None:
            target_abr = 192
    elif "hemat" in q or "low" in q or "kecil" in q:
        if target_abr is None:
            target_abr = 64
    return target_abr, target_ext


def _format_selector(mode: str, quality: str, preferred_format_id: str = "", strict_height: bool = True) -> str:
    if mode == "mp3":
        target_abr, target_ext = _parse_audio_quality_target(quality)
        parts = []
        if preferred_format_id:
            parts.append(f"{preferred_format_id}[acodec!=?none][vcodec=none]")
            parts.append(f"{preferred_format_id}[acodec!=?none]")
            parts.append(f"{preferred_format_id}")
        if target_abr and target_ext:
            max_abr = target_abr + 20
            parts.append(f"bestaudio[ext={target_ext}][abr<={max_abr}]")
            parts.append(f"bestaudio[abr<={max_abr}]")
            parts.append(f"bestaudio[ext={target_ext}]")
        elif target_abr:
            max_abr = target_abr + 20
            parts.append(f"bestaudio[abr<={max_abr}]")
        elif target_ext:
            parts.append(f"bestaudio[ext={target_ext}]")
        parts.extend([
            "bestaudio[ext=m4a]",
            "bestaudio[ext=webm]",
            "bestaudio[ext=mp3]",
            "bestaudio",
            "best[acodec!=?none]",
            "best",
        ])
        return "/".join(parts)

    max_h = _max_height_from_quality(quality)
    min_h = max(100, int(max_h * 0.85)) if strict_height else 0

    if strict_height:
        parts = []
        if preferred_format_id:
            parts.append(f"{preferred_format_id}[acodec!=none][vcodec!=none]")
            parts.append(f"{preferred_format_id}[acodec!=?none][vcodec!=?none]")
            parts.append(f"{preferred_format_id}")
        parts.extend([
            f"best[height>={min_h}][height<={max_h}][ext=mp4][acodec!=none][vcodec!=none]",
            f"best[height>={min_h}][height<={max_h}][ext=mp4][acodec!=?none][vcodec!=?none]",
            f"best[height>={min_h}][height<={max_h}][acodec!=none][vcodec!=none]",
            f"best[height>={min_h}][height<={max_h}][acodec!=?none][vcodec!=?none]",
            f"best[height>={min_h}][height<={max_h}][ext=mp4]",
            f"best[height>={min_h}][height<={max_h}]",
        ])
        return "/".join(parts)

    return (
        f"best[height<={max_h}][ext=mp4][acodec!=none][vcodec!=none]/"
        f"best[ext=mp4][acodec!=none][vcodec!=none]/"
        f"best[height<={max_h}][ext=mp4][acodec!=?none][vcodec!=?none]/"
        f"best[ext=mp4][acodec!=?none][vcodec!=?none]/"
        f"best[height<={max_h}][acodec!=?none][vcodec!=?none]/"
        f"best[height<={max_h}][ext=mp4]/"
        f"best[height<={max_h}]/"
        f"best[acodec!=?none][vcodec!=?none]/"
        "best"
    )


def _guess_mime(filename: str, mode: str) -> str:
    ext = os.path.splitext(filename)[1].lower()
    if ext == ".m4a":
        return "audio/mp4"
    if ext == ".mp3":
        return "audio/mpeg"
    if ext == ".webm" and mode == "mp3":
        return "audio/webm"
    return mimetypes.guess_type(filename)[0] or ("audio/mp4" if mode == "mp3" else "video/mp4")


def _estimate_size_bytes(fmt: dict, duration_sec) -> tuple:
    exact = fmt.get("filesize")
    if isinstance(exact, (int, float)) and exact > 0:
        return int(exact), False
    approx = fmt.get("filesize_approx")
    if isinstance(approx, (int, float)) and approx > 0:
        return int(approx), True
    tbr = fmt.get("tbr") or fmt.get("abr") or fmt.get("vbr")
    if isinstance(tbr, (int, float)) and tbr > 0 and isinstance(duration_sec, (int, float)) and duration_sec > 0:
        return int((tbr * 1000.0 / 8.0) * duration_sec), True
    return None, False


def _is_direct_https_format(fmt: dict) -> bool:
    url = fmt.get("url") or ""
    proto = (fmt.get("protocol") or "").lower()
    if not url.startswith("http"):
        return False
    if "m3u8" in proto or "dash" in proto or ".m3u8" in url or "manifest.googlevideo.com" in url:
        return False
    return True


def _pick_dash_pair(formats: list, max_h: int, preferred_v_id: str = ""):
    compatible_videos = []
    other_mp4_videos = []
    aac_audios = []
    other_m4a_audios = []

    for f in formats or []:
        if not _is_direct_https_format(f):
            continue
        ext = (f.get("ext") or "").lower()
        vcodec = (f.get("vcodec") or "none").lower()
        acodec = (f.get("acodec") or "none").lower()

        if vcodec != "none" and acodec == "none" and ext == "mp4":
            if "avc" in vcodec or "h264" in vcodec or "hvc" in vcodec or "hev" in vcodec:
                compatible_videos.append(f)
            else:
                other_mp4_videos.append(f)
        elif acodec != "none" and vcodec == "none" and ext in ("m4a", "mp4"):
            if "mp4a" in acodec or "aac" in acodec or ext == "m4a":
                aac_audios.append(f)
            else:
                other_m4a_audios.append(f)

    video_pool = compatible_videos if compatible_videos else other_mp4_videos
    audio_pool = aac_audios if aac_audios else other_m4a_audios
    if not video_pool or not audio_pool:
        return None

    under_or_equal = [f for f in video_pool if int(f.get("height") or 0) <= max_h]
    chosen_pool = under_or_equal if under_or_equal else video_pool

    def video_rank(f):
        h = int(f.get("height") or 0)
        vcodec = (f.get("vcodec") or "").lower()
        is_h264 = 1 if ("avc" in vcodec or "h264" in vcodec) else 0
        is_exact = 1 if h == max_h else 0
        is_pref = 1 if (preferred_v_id and str(f.get("format_id") or "") == str(preferred_v_id)) else 0
        height_score = h if under_or_equal else -h
        return (is_pref, is_exact, height_score, is_h264, f.get("tbr") or 0)

    chosen_pool.sort(key=video_rank, reverse=True)
    audio_pool.sort(key=lambda x: (1 if "mp4a" in (x.get("acodec") or "").lower() else 0, x.get("abr") or x.get("tbr") or 0), reverse=True)
    return chosen_pool[0], audio_pool[0]


def _build_format_options(all_formats: list, duration_sec) -> list:
    best_audio_size = 0
    audio_options_map = {}

    for f in all_formats:
        acodec = (f.get("acodec") or "none").lower()
        vcodec = (f.get("vcodec") or "none").lower()
        if acodec == "none" or vcodec != "none":
            continue
        ext = (f.get("ext") or "m4a").lower()
        if ext not in ("m4a", "mp3", "webm", "mp4", "ogg", "opus"):
            continue
        size_bytes, is_est = _estimate_size_bytes(f, duration_sec)
        abr = int(round(f.get("abr") or f.get("tbr") or 0))
        if ext in ("m4a", "mp4") and size_bytes and size_bytes > best_audio_size:
            best_audio_size = size_bytes

        bucket_abr = abr if abr > 0 else 128
        tier_label = "Tinggi" if bucket_abr >= 128 else ("Standar" if bucket_abr >= 96 else "Hemat")
        key = (ext, bucket_abr)
        prev = audio_options_map.get(key)
        score = (1 if _is_direct_https_format(f) else 0, 1 if ext == "m4a" else 0, 1 if size_bytes else 0, bucket_abr)
        if prev is None or score > prev["_score"]:
            codec_short = "AAC" if "mp4a" in acodec or ext == "m4a" else ("OPUS" if "opus" in acodec else ("MP3" if ext == "mp3" else acodec.split(".")[0].upper()))
            audio_options_map[key] = {
                "_score": score,
                "id": f"audio_{ext}_{bucket_abr}",
                "mode": "mp3",
                "label": f"{bucket_abr} kbps • {ext.upper()}",
                "quality": f"{bucket_abr}kbps {ext.upper()}",
                "detail": f"Audio {tier_label} • {codec_short}",
                "ext": ext,
                "height": None,
                "abr": bucket_abr,
                "sizeBytes": size_bytes,
                "sizeEstimated": is_est,
                "formatId": str(f.get("format_id") or ""),
            }

    video_options_map = {}
    for f in all_formats:
        vcodec = (f.get("vcodec") or "none").lower()
        acodec = (f.get("acodec") or "none").lower()
        if vcodec == "none":
            continue
        ext = (f.get("ext") or "mp4").lower()
        h = int(f.get("height") or 0)
        if h <= 0:
            continue
        if ext not in ("mp4", "webm", "mov"):
            continue

        is_muxed = acodec != "none"
        is_h264 = "avc" in vcodec or "h264" in vcodec
        is_hevc = "hvc" in vcodec or "hev" in vcodec
        is_direct = _is_direct_https_format(f)
        size_bytes, is_est = _estimate_size_bytes(f, duration_sec)
        if not is_muxed and size_bytes and best_audio_size:
            size_bytes = int(size_bytes + best_audio_size)
            is_est = True

        fps = int(round(f.get("fps") or 0))
        codec_name = "H.264" if is_h264 else ("HEVC" if is_hevc else vcodec.split(".")[0].upper())
        detail_parts = ["MP4" if (ext == "mp4" or is_h264) else ext.upper(), codec_name]
        if fps >= 50:
            detail_parts.append(f"{fps}fps")

        codec_rank = 2 if is_h264 else (1 if is_hevc else 0)
        score = (
            1 if is_direct else 0,
            1 if ext == "mp4" else 0,
            codec_rank,
            1 if is_muxed else 0,
            1 if size_bytes else 0,
            fps,
        )
        prev = video_options_map.get(h)
        if prev is None or score > prev["_score"]:
            hd_badge = " 4K" if h >= 2160 else (" QHD" if h >= 1440 else (" FHD" if h >= 1080 else (" HD" if h >= 720 else "")))
            video_options_map[h] = {
                "_score": score,
                "id": f"mp4_{h}",
                "mode": "mp4",
                "label": f"{h}p{hd_badge}",
                "quality": f"{h}p",
                "detail": " • ".join(detail_parts),
                "ext": "mp4" if (ext == "mp4" or is_h264) else ext,
                "height": h,
                "abr": None,
                "sizeBytes": size_bytes,
                "sizeEstimated": is_est,
                "formatId": str(f.get("format_id") or ""),
            }

    video_list = sorted(video_options_map.values(), key=lambda x: x["height"], reverse=True)
    audio_list = sorted(
        audio_options_map.values(),
        key=lambda x: (1 if x["ext"] in ("m4a", "mp3") else 0, x["abr"] or 0),
        reverse=True,
    )

    if not video_list:
        video_list.append({
            "_score": (0,),
            "id": "mp4_best",
            "mode": "mp4",
            "label": "Best Video (MP4)",
            "quality": "1080p",
            "detail": "MP4 • Auto",
            "ext": "mp4",
            "height": 1080,
            "abr": None,
            "sizeBytes": None,
            "sizeEstimated": True,
            "formatId": "",
        })
    if not audio_list:
        audio_list.append({
            "_score": (0,),
            "id": "audio_best",
            "mode": "mp3",
            "label": "Best Audio (M4A)",
            "quality": "128kbps M4A",
            "detail": "Audio • AAC",
            "ext": "m4a",
            "height": None,
            "abr": 128,
            "sizeBytes": None,
            "sizeEstimated": True,
            "formatId": "",
        })

    cleaned = []
    for item in video_list[:6] + audio_list[:8]:
        item.pop("_score", None)
        cleaned.append(item)
    return cleaned


def _collect_direct_candidates(url: str, mode: str, quality: str, preferred_format_id: str = "", max_profiles: int = 8) -> list:
    """Collect distinct direct HTTPS progressive & DASH pairs across YouTube clients or single generic extraction."""
    max_h = _max_height_from_quality(quality)
    min_h = max(100, int(max_h * 0.85))
    candidates = []
    seen_urls = set()
    profiles = _YT_CLIENT_PROFILES[:max_profiles] if _is_youtube_url(url) else [{}]

    for ex_args in profiles:
        opts = {
            "quiet": True,
            "no_warnings": True,
            "noplaylist": True,
            "skip_download": True,
            "cachedir": False,
            "socket_timeout": 15,
        }
        if ex_args:
            opts["extractor_args"] = ex_args

        try:
            with yt_dlp.YoutubeDL(opts) as ydl:
                info = ydl.extract_info(url, download=False)
                if not info:
                    continue
                is_youtube = "youtube" in (info.get("extractor_key") or "").lower()
                formats = info.get("formats") or []
                base_headers = info.get("http_headers") or {}
                title = info.get("title") or "WorkKit Media"
                vid_id = info.get("id") or "media"
                safe_title = _safe_filename(title)

                if not formats and _is_direct_https_format(info):
                    formats = [info]

                if mode == "mp3":
                    audio_fmts = [
                        f for f in formats
                        if _is_direct_https_format(f)
                        and (f.get("acodec") or "none") != "none"
                        and (f.get("vcodec") or "none") == "none"
                    ]
                    if not audio_fmts:
                        audio_fmts = [
                            f for f in formats
                            if _is_direct_https_format(f)
                            and (f.get("acodec") or "none") != "none"
                        ]
                    target_abr, target_ext = _parse_audio_quality_target(quality)

                    def _audio_rank(x):
                        fmt_id = str(x.get("format_id") or "")
                        x_ext = (x.get("ext") or "").lower()
                        x_abr = float(x.get("abr") or x.get("tbr") or 0)
                        exact_id = 1 if (preferred_format_id and fmt_id == preferred_format_id) else 0
                        ext_match = 1 if (target_ext and x_ext == target_ext) else 0
                        if target_abr is not None:
                            # Prefer closest bitrate to requested target (slight bonus for <= target so Hemat stays small)
                            abr_score = -abs(x_abr - target_abr)
                            return (exact_id, ext_match, abr_score, 1 if x_ext == "m4a" else 0)
                        return (exact_id, 1 if x_ext == "m4a" else 0, x_abr)

                    audio_fmts.sort(key=_audio_rank, reverse=True)
                    for af in audio_fmts[:2]:
                        u = af.get("url")
                        if u and u not in seen_urls:
                            seen_urls.add(u)
                            ext = af.get("ext") or "m4a"
                            filename = f"{safe_title}_{vid_id}.{ext}"
                            candidates.append({
                                "type": "progressive",
                                "formatId": str(af.get("format_id") or ""),
                                "streamUrl": u,
                                "headers": af.get("http_headers") or base_headers,
                                "filename": filename,
                                "title": title,
                                "mimeType": _guess_mime(filename, mode),
                                "contentLength": int(af.get("filesize") or af.get("filesize_approx") or 0),
                            })
                    if not is_youtube or (
                        preferred_format_id and any(c.get("formatId") == preferred_format_id for c in candidates)
                    ):
                        break
                    if len(candidates) >= 2 and not preferred_format_id:
                        break
                    continue

                def _is_prog_video(fmt):
                    if not _is_direct_https_format(fmt):
                        return False
                    vc = (fmt.get("vcodec") or "").lower()
                    ac = (fmt.get("acodec") or "").lower()
                    if vc == "none":
                        return False
                    if is_youtube:
                        return vc not in ("", "none") and ac not in ("", "none")
                    if ac == "none":
                        return False
                    return vc != "none" or (fmt.get("ext") or "").lower() in ("mp4", "mov", "m4v", "webm")

                prog_fmts = [f for f in formats if _is_prog_video(f)]
                prog_fmts.sort(
                    key=lambda x: (
                        1 if preferred_format_id and str(x.get("format_id") or "") == preferred_format_id else 0,
                        1 if x.get("ext") == "mp4" else 0,
                        1 if min_h <= int(x.get("height") or 0) <= max_h else 0,
                        int(x.get("height") or 0) if int(x.get("height") or 0) <= max_h else -int(x.get("height") or 0),
                        x.get("tbr") or 0,
                    ),
                    reverse=True,
                )

                exact_prog = [pf for pf in prog_fmts if min_h <= int(pf.get("height") or 0) <= max_h]
                other_prog = [pf for pf in prog_fmts if pf not in exact_prog]

                for pf in exact_prog[:2]:
                    u = pf.get("url")
                    if u and u not in seen_urls:
                        seen_urls.add(u)
                        ext = pf.get("ext") or "mp4"
                        filename = f"{safe_title}_{vid_id}.{ext}"
                        candidates.append({
                            "type": "progressive",
                            "formatId": str(pf.get("format_id") or ""),
                            "streamUrl": u,
                            "headers": pf.get("http_headers") or base_headers,
                            "filename": filename,
                            "title": title,
                            "mimeType": _guess_mime(filename, mode),
                            "contentLength": int(pf.get("filesize") or pf.get("filesize_approx") or 0),
                        })

                pair = _pick_dash_pair(formats, max_h, preferred_format_id)
                if pair:
                    vf, af = pair
                    vu = vf.get("url")
                    au = af.get("url")
                    pair_key = f"{vu}|{au}"
                    if vu and au and pair_key not in seen_urls:
                        seen_urls.add(pair_key)
                        filename = f"{safe_title}_{vid_id}.mp4"
                        candidates.append({
                            "type": "dash_pair",
                            "formatId": str(vf.get("format_id") or ""),
                            "videoUrl": vu,
                            "videoHeaders": vf.get("http_headers") or base_headers,
                            "audioUrl": au,
                            "audioHeaders": af.get("http_headers") or base_headers,
                            "filename": filename,
                            "title": title,
                            "mimeType": "video/mp4",
                        })

                other_prog.sort(
                    key=lambda x: (1 if x.get("ext") == "mp4" else 0, x.get("height") or 0, x.get("tbr") or 0),
                    reverse=True,
                )
                for pf in other_prog[:1]:
                    u = pf.get("url")
                    if u and u not in seen_urls:
                        seen_urls.add(u)
                        ext = pf.get("ext") or "mp4"
                        filename = f"{safe_title}_{vid_id}.{ext}"
                        candidates.append({
                            "type": "progressive",
                            "formatId": str(pf.get("format_id") or ""),
                            "streamUrl": u,
                            "headers": pf.get("http_headers") or base_headers,
                            "filename": filename,
                            "title": title,
                            "mimeType": _guess_mime(filename, mode),
                            "contentLength": int(pf.get("filesize") or pf.get("filesize_approx") or 0),
                        })

                if not is_youtube or len(candidates) >= 4:
                    break
        except Exception:
            continue

    return candidates


def _collect_hls_candidates(url: str, mode: str, quality: str, preferred_format_id: str = "") -> list:
    if mode == "mp3":
        return []
    max_h = _max_height_from_quality(quality)
    candidates = []
    opts = {
        "quiet": True,
        "no_warnings": True,
        "noplaylist": True,
        "skip_download": True,
        "cachedir": False,
        "socket_timeout": 15,
    }
    try:
        with yt_dlp.YoutubeDL(opts) as ydl:
            info = ydl.extract_info(url, download=False)
            if not info:
                return []
            formats = info.get("formats") or []
            base_headers = info.get("http_headers") or {}
            title = info.get("title") or "WorkKit Media"
            vid_id = info.get("id") or "media"
            safe_title = _safe_filename(title)
            duration_sec = float(info.get("duration") or 0)

            hls_fmts = [
                f for f in formats
                if (f.get("url") or "").startswith("http")
                and ("m3u8" in (f.get("protocol") or "").lower() or ".m3u8" in (f.get("url") or "").lower())
                and (f.get("vcodec") or "none").lower() != "none"
            ]
            hls_fmts.sort(
                key=lambda x: (
                    1 if preferred_format_id and str(x.get("format_id") or "") == preferred_format_id else 0,
                    1 if int(x.get("height") or 0) <= max_h else 0,
                    int(x.get("height") or 0) if int(x.get("height") or 0) <= max_h else -int(x.get("height") or 0),
                    x.get("tbr") or 0,
                ),
                reverse=True,
            )
            seen = set()
            for hf in hls_fmts[:2]:
                u = hf.get("url")
                if not u or u in seen:
                    continue
                seen.add(u)
                filename = f"{safe_title}_{vid_id}.mp4"
                candidates.append({
                    "type": "hls_ffmpeg",
                    "formatId": str(hf.get("format_id") or ""),
                    "streamUrl": u,
                    "headers": hf.get("http_headers") or base_headers,
                    "filename": filename,
                    "title": title,
                    "mimeType": "video/mp4",
                    "durationSec": duration_sec,
                })
    except Exception:
        pass
    return candidates


def inspect_url_with_context(url: str, js_bridge=None, web_context_json: str = "") -> str:
    prev_js = _set_active_js_evaluator(js_bridge)
    last_err = "No media metadata found"
    merged_info = None
    all_formats = []
    profiles = _YT_CLIENT_PROFILES[:8] if _is_youtube_url(url) else [{}]

    try:
        web_ctx = None
        if web_context_json:
            try:
                web_ctx = json.loads(web_context_json)
            except Exception:
                web_ctx = None

        if _is_missav_url(url) or (web_ctx and (web_ctx.get("html") or web_ctx.get("interceptedUrls"))):
            missav_info, status_code, status_err = _extract_missav_info(url, web_ctx)
            if missav_info is not None:
                title = missav_info.get("title") or "WorkKit Media"
                uploader = missav_info.get("uploader") or "MissAV"
                duration = missav_info.get("duration")
                options = _build_format_options(missav_info.get("formats") or [], duration)
                return json.dumps({
                    "ok": True,
                    "title": title,
                    "author": uploader,
                    "duration": duration,
                    "ext": "mp4",
                    "contentLength": None,
                    "extractor": "MissAV",
                    "filename": _safe_filename(title),
                    "formats": options,
                })
            if status_code == "CANCELLED":
                return json.dumps({
                    "ok": False,
                    "cancelled": True,
                    "needsWebView": False,
                    "error": status_err or "Dibatalkan oleh pengguna",
                })
            if status_code == "NEED_WEBVIEW":
                return json.dumps({
                    "ok": False,
                    "needsWebView": True,
                    "error": status_err or "Cloudflare challenge requires WebView",
                })
            if _is_missav_url(url):
                return json.dumps({
                    "ok": False,
                    "needsWebView": not bool(web_ctx and web_ctx.get("html")),
                    "error": status_err or "Gagal mengekstrak video dari halaman",
                })

        for ex_args in profiles:
            opts = {
                "quiet": True,
                "no_warnings": True,
                "noplaylist": True,
                "skip_download": True,
                "cachedir": False,
                "socket_timeout": 15,
            }
            if ex_args:
                opts["extractor_args"] = ex_args
            try:
                with yt_dlp.YoutubeDL(opts) as ydl:
                    info = ydl.extract_info(url, download=False)
                    if not info:
                        continue
                    if merged_info is None:
                        merged_info = info
                    fmts = info.get("formats") or []
                    if fmts:
                        all_formats.extend(fmts)
                    elif info.get("url"):
                        all_formats.append(info)

                    is_youtube = "youtube" in (info.get("extractor_key") or "").lower()
                    if not is_youtube:
                        break

                    vid_heights = {int(f.get("height") or 0) for f in all_formats if (f.get("vcodec") or "none") != "none" and (f.get("height") or 0) > 0}
                    has_direct_audio = any(
                        _is_direct_https_format(f)
                        and (f.get("acodec") or "none") != "none"
                        and (f.get("vcodec") or "none") == "none"
                        for f in all_formats
                    )
                    if len(vid_heights) >= 2 and has_direct_audio:
                        break
            except Exception as exc:
                last_err = str(exc)

        if merged_info is not None:
            title = merged_info.get("title") or "WorkKit Media"
            uploader = merged_info.get("uploader") or merged_info.get("channel") or merged_info.get("extractor_key") or "Media"
            ext = merged_info.get("ext") or "mp4"
            duration = merged_info.get("duration")
            filesize = merged_info.get("filesize") or merged_info.get("filesize_approx")
            options = _build_format_options(all_formats, duration)

            return json.dumps(
                {
                    "ok": True,
                    "title": title,
                    "author": uploader,
                    "duration": duration,
                    "ext": ext,
                    "contentLength": int(filesize) if filesize else None,
                    "extractor": merged_info.get("extractor_key") or "generic",
                    "filename": _safe_filename(title),
                    "formats": options,
                }
            )

        if "403" in last_err or "cloudflare" in last_err.lower():
            return json.dumps({"ok": False, "needsWebView": True, "error": last_err})
        return json.dumps({"ok": False, "error": last_err})
    finally:
        _restore_active_js_evaluator(prev_js)


def inspect_url(url: str, js_bridge=None) -> str:
    return inspect_url_with_context(url, js_bridge=js_bridge, web_context_json="")


def _download_with_ytdlp_opts(url: str, opts: dict):
    with yt_dlp.YoutubeDL(opts) as ydl:
        info = ydl.extract_info(url, download=True)
        if not info:
            return None, None
        filepath = None
        requested = info.get("requested_downloads")
        if isinstance(requested, list) and len(requested) > 0:
            filepath = requested[0].get("filepath")
        if not filepath:
            filepath = ydl.prepare_filename(info)
        if not filepath or not os.path.exists(filepath):
            return None, None
        return info, filepath


def download_media_ytdlp(
    url: str,
    output_dir: str,
    mode: str = "mp4",
    quality: str = "1080p",
    callback=None,
    task_id: str = "",
    preferred_format_id: str = "",
) -> str:
    return download_media(
        url,
        output_dir,
        mode=mode,
        quality=quality,
        callback=callback,
        task_id=task_id,
        preferred_format_id=preferred_format_id,
        allow_native_direct=False,
    )


def _build_missav_native_candidates(url: str, mode: str, quality: str, preferred_format_id: str, web_ctx: dict):
    missav_info, status_code, status_err = _extract_missav_info(url, web_ctx)
    if not missav_info:
        if preferred_format_id and (preferred_format_id.startswith("hls_url::") or preferred_format_id.startswith("hls_audio::")):
            direct_hls_url = preferred_format_id.split("::", 1)[1]
            if direct_hls_url.startswith("http"):
                ctx = web_ctx or {}
                origin = _origin_from_url(ctx.get("finalUrl") or url) or "https://missav.ws"
                headers = {
                    "User-Agent": ctx.get("userAgent") or _DEFAULT_BROWSER_UA,
                    "Referer": origin + "/",
                    "Origin": origin,
                }
                if ctx.get("cookies"):
                    headers["Cookie"] = ctx.get("cookies")
                vid_id = urllib.parse.urlparse(url).path.strip("/").split("/")[-1] or "missav"
                safe_title = _safe_filename(ctx.get("title") or vid_id)
                return [{
                    "type": "hls_native",
                    "formatId": preferred_format_id,
                    "streamUrl": direct_hls_url,
                    "headers": headers,
                    "filename": f"{safe_title}_{vid_id}.mp4",
                    "title": ctx.get("title") or safe_title,
                    "mimeType": "video/mp4",
                    "durationSec": 0.0,
                }], "OK", ""
        if status_code == "NEED_WEBVIEW":
            return None, "NEED_WEBVIEW", status_err
        return [], status_code, status_err

    title = missav_info.get("title") or "MissAV Video"
    vid_id = missav_info.get("id") or "missav"
    safe_title = _safe_filename(title)
    duration_sec = float(missav_info.get("duration") or 0)
    formats = missav_info.get("formats") or []
    headers = missav_info.get("http_headers") or {}
    max_h = _max_height_from_quality(quality)

    candidates = []
    if preferred_format_id and (preferred_format_id.startswith("hls_url::") or preferred_format_id.startswith("hls_audio::")):
        pref_url = preferred_format_id.split("::", 1)[1]
        if pref_url.startswith("http"):
            candidates.append({
                "type": "hls_native",
                "formatId": preferred_format_id,
                "streamUrl": pref_url,
                "headers": headers,
                "filename": f"{safe_title}_{vid_id}.mp4",
                "title": title,
                "mimeType": "video/mp4",
                "durationSec": duration_sec,
            })

    video_fmts = [f for f in formats if (f.get("vcodec") or "none") != "none" and f.get("url")]
    if mode == "mp3":
        # Prefer lightest variant for faster Audio Only extraction
        video_fmts.sort(key=lambda x: int(x.get("height") or 9999))
    else:
        video_fmts.sort(
            key=lambda x: (
                1 if int(x.get("height") or 0) <= max_h else 0,
                int(x.get("height") or 0) if int(x.get("height") or 0) <= max_h else -int(x.get("height") or 0),
                x.get("tbr") or 0,
            ),
            reverse=True,
        )

    seen_urls = {c["streamUrl"] for c in candidates}
    for vf in video_fmts[:3]:
        u = vf["url"]
        if u in seen_urls:
            continue
        seen_urls.add(u)
        candidates.append({
            "type": "hls_native",
            "formatId": str(vf.get("format_id") or ""),
            "streamUrl": u,
            "headers": vf.get("http_headers") or headers,
            "filename": f"{safe_title}_{vid_id}.mp4",
            "title": title,
            "mimeType": "video/mp4",
            "durationSec": duration_sec,
        })

    return candidates, "OK", ""


def download_media_with_context(
    url: str,
    output_dir: str,
    mode: str = "mp4",
    quality: str = "1080p",
    callback=None,
    task_id: str = "",
    preferred_format_id: str = "",
    allow_native_direct: bool = True,
    web_context_json: str = "",
) -> str:
    os.makedirs(output_dir, exist_ok=True)
    prev_js = _set_active_js_evaluator(callback)
    last_pct = [-1]
    last_bytes = [0]
    stage_offset = [0]
    stage_span = [100]

    def _is_cancelled() -> bool:
        if callback is None:
            return False
        try:
            if hasattr(callback, "isCancelled"):
                return bool(callback.isCancelled(task_id))
        except Exception:
            pass
        return False

    def progress_hook(d):
        if _is_cancelled():
            raise RuntimeError("DOWNLOAD_CANCELLED")
        if callback is None:
            return
        status = d.get("status")
        if status == "downloading":
            total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
            downloaded = d.get("downloaded_bytes") or 0
            raw_pct = int((downloaded * 100) / total) if total > 0 else 20
            scaled = stage_offset[0] + int((max(1, min(98, raw_pct)) * stage_span[0]) / 100)
            scaled = max(1, min(98, scaled))
            if scaled != last_pct[0] or (downloaded - last_bytes[0]) >= 262144:
                last_pct[0] = scaled
                last_bytes[0] = int(downloaded)
                try:
                    callback.emitProgress(task_id, scaled, int(downloaded), int(total))
                except Exception:
                    pass
        elif status == "finished":
            try:
                total = int(d.get("total_bytes") or d.get("downloaded_bytes") or 0)
                done_pct = min(99, stage_offset[0] + stage_span[0])
                callback.emitProgress(task_id, done_pct, total, total)
            except Exception:
                pass

    try:
        if _is_cancelled():
            return json.dumps({"ok": False, "cancelled": True, "error": "Dibatalkan oleh pengguna"})

        web_ctx = None
        if web_context_json:
            try:
                web_ctx = json.loads(web_context_json)
            except Exception:
                web_ctx = None

        if allow_native_direct and (_is_missav_url(url) or (web_ctx and (web_ctx.get("html") or web_ctx.get("interceptedUrls")))):
            hls_cands, status_code, status_err = _build_missav_native_candidates(
                url, mode, quality, preferred_format_id, web_ctx
            )
            if status_code == "NEED_WEBVIEW":
                return json.dumps({
                    "ok": False,
                    "needsWebView": True,
                    "error": status_err or "Cloudflare challenge requires WebView",
                })
            if hls_cands:
                return json.dumps({
                    "ok": True,
                    "needsNativeDownload": True,
                    "candidate": hls_cands[0],
                    "alternateCandidates": hls_cands[1:3],
                })
            if _is_missav_url(url):
                return json.dumps({
                    "ok": False,
                    "needsWebView": not bool(web_ctx and web_ctx.get("html")),
                    "error": status_err or "Stream HLS tidak ditemukan",
                })

        # Fast-path: extract direct HTTPS URL (with Android V8 n/sig challenge solved) so Java
        # can download via multi-connection 2 MB bounded HTTP Range requests instead of single-socket Python.
        if allow_native_direct:
            direct_candidates = _collect_direct_candidates(url, mode, quality, preferred_format_id, max_profiles=5)
            if direct_candidates:
                if preferred_format_id:
                    exact = [c for c in direct_candidates if c.get("formatId") == preferred_format_id]
                    if exact:
                        direct_candidates = exact + [c for c in direct_candidates if c not in exact]
                return json.dumps({
                    "ok": True,
                    "needsNativeDownload": True,
                    "candidate": direct_candidates[0],
                    "alternateCandidates": direct_candidates[1:3],
                })

        strict_fmt = _format_selector(mode, quality, preferred_format_id, strict_height=True)
        max_h = _max_height_from_quality(quality)
        last_error = "Extraction failed"
        is_yt_url = _is_youtube_url(url)
        profiles = _YT_CLIENT_PROFILES if is_yt_url else [{}]

        for ex_args in profiles:
            if _is_cancelled():
                return json.dumps({"ok": False, "cancelled": True, "error": "Dibatalkan oleh pengguna"})
            stage_offset[0] = 0
            stage_span[0] = 100
            opts = {
                "quiet": True,
                "no_warnings": True,
                "noplaylist": True,
                "cachedir": False,
                "socket_timeout": 15,
                "buffersize": 131072,
                "http_chunk_size": 2097152,
                "concurrent_fragment_downloads": 4,
                "hls_prefer_native": True,
                "format": strict_fmt,
                "restrictfilenames": True,
                "retries": 2,
                "fragment_retries": 2,
                "extractor_retries": 2,
                "outtmpl": os.path.join(output_dir, "%(title).50B_%(id)s.%(ext)s"),
                "progress_hooks": [progress_hook],
            }
            if ex_args:
                opts["extractor_args"] = ex_args

            try:
                info, filepath = _download_with_ytdlp_opts(url, opts)
                if info and filepath:
                    filename = os.path.basename(filepath)
                    return json.dumps(
                        {
                            "ok": True,
                            "needsMux": False,
                            "filePath": filepath,
                            "filename": filename,
                            "title": info.get("title") or filename,
                            "sizeBytes": os.path.getsize(filepath),
                            "mimeType": _guess_mime(filename, mode),
                        }
                    )
            except Exception as exc:
                if _is_cancelled() or "DOWNLOAD_CANCELLED" in str(exc):
                    return json.dumps({"ok": False, "cancelled": True, "error": "Dibatalkan oleh pengguna"})
                last_error = str(exc)

            if mode != "mp3":
                try:
                    probe_opts = {
                        "quiet": True,
                        "no_warnings": True,
                        "noplaylist": True,
                        "skip_download": True,
                        "cachedir": False,
                        "socket_timeout": 15,
                    }
                    if ex_args:
                        probe_opts["extractor_args"] = ex_args

                    with yt_dlp.YoutubeDL(probe_opts) as ydl:
                        info = ydl.extract_info(url, download=False)
                    pair = _pick_dash_pair((info or {}).get("formats") or [], max_h, preferred_format_id) if info else None
                    if pair:
                        vf, af = pair
                        v_id = vf.get("format_id")
                        a_id = af.get("format_id")
                        if v_id and a_id:
                            safe_title = _safe_filename(info.get("title") or "WorkKit_Video")
                            vid_id = info.get("id") or "media"
                            v_tpl = os.path.join(output_dir, f"{safe_title}_{vid_id}.part_video.%(ext)s")
                            a_tpl = os.path.join(output_dir, f"{safe_title}_{vid_id}.part_audio.%(ext)s")

                            stage_offset[0] = 0
                            stage_span[0] = 75
                            v_opts = {
                                "quiet": True,
                                "no_warnings": True,
                                "noplaylist": True,
                                "cachedir": False,
                                "format": str(v_id),
                                "socket_timeout": 15,
                                "buffersize": 131072,
                                "http_chunk_size": 2097152,
                                "concurrent_fragment_downloads": 4,
                                "retries": 2,
                                "outtmpl": v_tpl,
                                "progress_hooks": [progress_hook],
                            }
                            if ex_args:
                                v_opts["extractor_args"] = ex_args
                            _, v_path = _download_with_ytdlp_opts(url, v_opts)

                            if v_path and os.path.exists(v_path):
                                stage_offset[0] = 75
                                stage_span[0] = 24
                                a_opts = {
                                    "quiet": True,
                                    "no_warnings": True,
                                    "noplaylist": True,
                                    "cachedir": False,
                                    "format": str(a_id),
                                    "socket_timeout": 15,
                                    "buffersize": 131072,
                                    "http_chunk_size": 2097152,
                                    "concurrent_fragment_downloads": 4,
                                    "retries": 2,
                                    "outtmpl": a_tpl,
                                    "progress_hooks": [progress_hook],
                                }
                                if ex_args:
                                    a_opts["extractor_args"] = ex_args
                                _, a_path = _download_with_ytdlp_opts(url, a_opts)

                                if a_path and os.path.exists(a_path):
                                    return json.dumps(
                                        {
                                            "ok": True,
                                            "needsMux": True,
                                            "videoPath": v_path,
                                            "audioPath": a_path,
                                            "filename": f"{safe_title}_{vid_id}.mp4",
                                            "title": info.get("title") or safe_title,
                                            "mimeType": "video/mp4",
                                        }
                                    )
                                try:
                                    os.remove(v_path)
                                except Exception:
                                    pass
                except Exception as exc:
                    if _is_cancelled() or "DOWNLOAD_CANCELLED" in str(exc):
                        return json.dumps({"ok": False, "cancelled": True, "error": "Dibatalkan oleh pengguna"})
                    last_error = str(exc)

        if mode != "mp3":
            relaxed_fmt = _format_selector(mode, quality, "", strict_height=False)
            relaxed_profiles = _YT_CLIENT_PROFILES[:4] if is_yt_url else [{}]
            for ex_args in relaxed_profiles:
                if _is_cancelled():
                    return json.dumps({"ok": False, "cancelled": True, "error": "Dibatalkan oleh pengguna"})
                stage_offset[0] = 0
                stage_span[0] = 100
                opts = {
                    "quiet": True,
                    "no_warnings": True,
                    "noplaylist": True,
                    "cachedir": False,
                    "socket_timeout": 15,
                    "buffersize": 131072,
                    "http_chunk_size": 2097152,
                    "concurrent_fragment_downloads": 4,
                    "hls_prefer_native": True,
                    "format": relaxed_fmt,
                    "restrictfilenames": True,
                    "retries": 2,
                    "fragment_retries": 2,
                    "extractor_retries": 2,
                    "outtmpl": os.path.join(output_dir, "%(title).50B_%(id)s.%(ext)s"),
                    "progress_hooks": [progress_hook],
                }
                if ex_args:
                    opts["extractor_args"] = ex_args
                try:
                    info, filepath = _download_with_ytdlp_opts(url, opts)
                    if info and filepath:
                        filename = os.path.basename(filepath)
                        return json.dumps(
                            {
                                "ok": True,
                                "needsMux": False,
                                "filePath": filepath,
                                "filename": filename,
                                "title": info.get("title") or filename,
                                "sizeBytes": os.path.getsize(filepath),
                                "mimeType": _guess_mime(filename, mode),
                            }
                        )
                except Exception as exc:
                    if _is_cancelled() or "DOWNLOAD_CANCELLED" in str(exc):
                        return json.dumps({"ok": False, "cancelled": True, "error": "Dibatalkan oleh pengguna"})
                    last_error = str(exc)

        if _is_cancelled():
            return json.dumps({"ok": False, "cancelled": True, "error": "Dibatalkan oleh pengguna"})

        candidates = _collect_direct_candidates(url, mode, quality, preferred_format_id)
        if not candidates and mode != "mp3":
            candidates = _collect_hls_candidates(url, mode, quality, preferred_format_id)
        payload = {"ok": False, "error": last_error}
        if candidates:
            payload["fallbackCandidates"] = candidates
        return json.dumps(payload)
    finally:
        _restore_active_js_evaluator(prev_js)


def download_media(
    url: str,
    output_dir: str,
    mode: str = "mp4",
    quality: str = "1080p",
    callback=None,
    task_id: str = "",
    preferred_format_id: str = "",
    allow_native_direct: bool = True,
) -> str:
    return download_media_with_context(
        url,
        output_dir,
        mode=mode,
        quality=quality,
        callback=callback,
        task_id=task_id,
        preferred_format_id=preferred_format_id,
        allow_native_direct=allow_native_direct,
        web_context_json="",
    )
