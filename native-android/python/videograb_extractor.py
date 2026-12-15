import json
import mimetypes
import os
import threading
import certifi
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


def _set_active_js_evaluator(bridge_obj):
    global _DEFAULT_JS_EVALUATOR
    prev_thread = getattr(_THREAD_JS_EVALUATOR, "fn", None)
    with _JS_EVAL_LOCK:
        prev_default = _DEFAULT_JS_EVALUATOR
        fn = None
        if bridge_obj is not None and hasattr(bridge_obj, "evalJs"):
            fn = bridge_obj.evalJs
        _THREAD_JS_EVALUATOR.fn = fn
        if fn is not None:
            _DEFAULT_JS_EVALUATOR = fn
    return prev_thread, prev_default


def _restore_active_js_evaluator(prev_state):
    global _DEFAULT_JS_EVALUATOR
    prev_thread, prev_default = prev_state
    _THREAD_JS_EVALUATOR.fn = prev_thread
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


def _format_selector(mode: str, quality: str, preferred_format_id: str = "", strict_height: bool = True) -> str:
    if mode == "mp3":
        if preferred_format_id:
            return (
                f"{preferred_format_id}[acodec!=?none][vcodec=none]/"
                f"{preferred_format_id}[acodec!=?none]/"
                f"{preferred_format_id}/"
                "bestaudio[ext=m4a]/bestaudio[ext=mp3]/bestaudio/best[acodec!=?none]/best"
            )
        return "bestaudio[ext=m4a]/bestaudio[ext=mp3]/bestaudio/best[acodec!=?none]/best"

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
        key = (ext, bucket_abr)
        prev = audio_options_map.get(key)
        score = (1 if _is_direct_https_format(f) else 0, 1 if ext == "m4a" else 0, 1 if size_bytes else 0, bucket_abr)
        if prev is None or score > prev["_score"]:
            codec_short = "AAC" if "mp4a" in acodec or ext == "m4a" else ("MP3" if ext == "mp3" else acodec.split(".")[0].upper())
            audio_options_map[key] = {
                "_score": score,
                "id": f"audio_{ext}_{bucket_abr}",
                "mode": "mp3",
                "label": f"{bucket_abr} kbps • {ext.upper()}",
                "quality": f"{bucket_abr}kbps {ext.upper()}",
                "detail": f"Audio • {codec_short}",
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
    for item in video_list[:6] + audio_list[:5]:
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
                    audio_fmts.sort(
                        key=lambda x: (
                            1 if preferred_format_id and str(x.get("format_id") or "") == preferred_format_id else 0,
                            1 if x.get("ext") == "m4a" else 0,
                            x.get("abr") or x.get("tbr") or 0,
                        ),
                        reverse=True,
                    )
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


def inspect_url(url: str, js_bridge=None) -> str:
    prev_js = _set_active_js_evaluator(js_bridge)
    last_err = "No media metadata found"
    merged_info = None
    all_formats = []
    profiles = _YT_CLIENT_PROFILES[:8] if _is_youtube_url(url) else [{}]

    try:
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

        return json.dumps({"ok": False, "error": last_err})
    finally:
        _restore_active_js_evaluator(prev_js)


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
