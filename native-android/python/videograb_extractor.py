import json
import mimetypes
import os
import certifi
import yt_dlp

os.environ["SSL_CERT_FILE"] = certifi.where()
os.environ["REQUESTS_CA_BUNDLE"] = certifi.where()


def _safe_filename(title: str) -> str:
    safe = "".join(c if c.isalnum() or c in ("-", "_", ".") else "_" for c in (title or "")).strip("_")
    return (safe or "workkit_media")[:60]


def _max_height_from_quality(quality: str) -> int:
    q = (quality or "").lower()
    if "720" in q:
        return 720
    if "480" in q:
        return 480
    if "360" in q:
        return 360
    if "1080" in q:
        return 1080
    return 1080


def _format_selector(mode: str, quality: str) -> str:
    if mode == "mp3":
        return "bestaudio[ext=m4a]/bestaudio[ext=mp3]/bestaudio/best"
    max_h = _max_height_from_quality(quality)
    return (
        f"best[height<={max_h}][ext=mp4][acodec!=none][vcodec!=none]/"
        f"best[ext=mp4][acodec!=none][vcodec!=none]/"
        f"best[height<={max_h}][ext=mp4]/"
        f"best[ext=mp4]/"
        f"best[height<={max_h}]/best"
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


def _is_direct_https_format(fmt: dict) -> bool:
    url = fmt.get("url") or ""
    proto = (fmt.get("protocol") or "").lower()
    if not url.startswith("http"):
        return False
    if "m3u8" in proto or "dash" in proto or ".m3u8" in url or "manifest.googlevideo.com" in url:
        return False
    return True


def _pick_dash_pair(formats: list, max_h: int):
    avc_videos = []
    other_mp4_videos = []
    m4a_audios = []

    for f in formats or []:
        if not _is_direct_https_format(f):
            continue
        ext = (f.get("ext") or "").lower()
        vcodec = (f.get("vcodec") or "none").lower()
        acodec = (f.get("acodec") or "none").lower()
        h = f.get("height") or 0

        if vcodec != "none" and acodec == "none" and ext == "mp4":
            if h <= max_h or max_h >= 1080:
                if vcodec.startswith("avc1") or vcodec.startswith("h264"):
                    avc_videos.append(f)
                else:
                    other_mp4_videos.append(f)
        elif acodec != "none" and vcodec == "none" and ext in ("m4a", "mp4"):
            m4a_audios.append(f)

    video_pool = avc_videos if avc_videos else other_mp4_videos
    if not video_pool or not m4a_audios:
        return None

    video_pool.sort(key=lambda x: (x.get("height") or 0, x.get("tbr") or 0), reverse=True)
    m4a_audios.sort(key=lambda x: (x.get("abr") or x.get("tbr") or 0), reverse=True)
    return video_pool[0], m4a_audios[0]


def _collect_direct_candidates(url: str, mode: str, quality: str) -> list:
    """Collect distinct direct HTTPS progressive & DASH pairs across multiple YouTube clients."""
    max_h = _max_height_from_quality(quality)
    client_profiles = [
        {"youtube": {"player_client": ["android_vr"]}},
        {"youtube": {"player_client": ["android"]}},
        {"youtube": {"player_client": ["mediaconnect"]}},
        {"youtube": {"player_client": ["ios"]}},
        {"youtube": {"player_client": ["tv_simply"]}},
        {"youtube": {"player_client": ["web_embedded"]}},
        {"youtube": {"player_client": ["tv"]}},
        {"youtube": {"player_client": ["web_safari"]}},
        {"youtube": {"player_client": ["mweb"]}},
        {},
    ]

    candidates = []
    seen_urls = set()

    for ex_args in client_profiles:
        opts = {
            "quiet": True,
            "no_warnings": True,
            "noplaylist": True,
            "skip_download": True,
            "cachedir": False,
        }
        if ex_args:
            opts["extractor_args"] = ex_args

        try:
            with yt_dlp.YoutubeDL(opts) as ydl:
                info = ydl.extract_info(url, download=False)
                if not info:
                    continue
                formats = info.get("formats") or []
                base_headers = info.get("http_headers") or {}
                title = info.get("title") or "WorkKit Media"
                vid_id = info.get("id") or "media"
                safe_title = _safe_filename(title)

                if mode == "mp3":
                    audio_fmts = [
                        f for f in formats
                        if _is_direct_https_format(f)
                        and (f.get("acodec") or "none") != "none"
                        and (f.get("vcodec") or "none") == "none"
                    ]
                    audio_fmts.sort(
                        key=lambda x: (1 if x.get("ext") == "m4a" else 0, x.get("abr") or x.get("tbr") or 0),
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
                                "streamUrl": u,
                                "headers": af.get("http_headers") or base_headers,
                                "filename": filename,
                                "title": title,
                                "mimeType": _guess_mime(filename, mode),
                            })
                    continue

                # Video mode: 1) Progressive muxed MP4 formats (360p/720p)
                prog_fmts = [
                    f for f in formats
                    if _is_direct_https_format(f)
                    and (f.get("vcodec") or "none") != "none"
                    and (f.get("acodec") or "none") != "none"
                ]
                prog_fmts.sort(
                    key=lambda x: (1 if x.get("ext") == "mp4" else 0, x.get("height") or 0, x.get("tbr") or 0),
                    reverse=True,
                )
                for pf in prog_fmts[:2]:
                    u = pf.get("url")
                    if u and u not in seen_urls:
                        seen_urls.add(u)
                        ext = pf.get("ext") or "mp4"
                        filename = f"{safe_title}_{vid_id}.{ext}"
                        candidates.append({
                            "type": "progressive",
                            "streamUrl": u,
                            "headers": pf.get("http_headers") or base_headers,
                            "filename": filename,
                            "title": title,
                            "mimeType": _guess_mime(filename, mode),
                        })

                # 2) Separate H.264 MP4 video + M4A audio pair for native Android MediaMuxer
                pair = _pick_dash_pair(formats, max_h)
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
                            "videoUrl": vu,
                            "videoHeaders": vf.get("http_headers") or base_headers,
                            "audioUrl": au,
                            "audioHeaders": af.get("http_headers") or base_headers,
                            "filename": filename,
                            "title": title,
                            "mimeType": "video/mp4",
                        })

                if len(candidates) >= 16:
                    break
        except Exception:
            continue

    return candidates


def inspect_url(url: str) -> str:
    client_profiles = [
        {"youtube": {"player_client": ["android_vr"]}},
        {"youtube": {"player_client": ["web_safari"]}},
        {"youtube": {"player_client": ["tv_simply"]}},
        {},
    ]
    last_err = "No media metadata found"
    for ex_args in client_profiles:
        opts = {
            "quiet": True,
            "no_warnings": True,
            "noplaylist": True,
            "skip_download": True,
            "cachedir": False,
        }
        if ex_args:
            opts["extractor_args"] = ex_args
        try:
            with yt_dlp.YoutubeDL(opts) as ydl:
                info = ydl.extract_info(url, download=False)
                if not info:
                    continue
                title = info.get("title") or "WorkKit Media"
                uploader = info.get("uploader") or info.get("channel") or info.get("extractor_key") or "Media"
                ext = info.get("ext") or "mp4"
                filesize = info.get("filesize") or info.get("filesize_approx")
                return json.dumps(
                    {
                        "ok": True,
                        "title": title,
                        "author": uploader,
                        "duration": info.get("duration"),
                        "ext": ext,
                        "contentLength": int(filesize) if filesize else None,
                        "extractor": info.get("extractor_key") or "generic",
                        "filename": _safe_filename(title),
                    }
                )
        except Exception as exc:
            last_err = str(exc)
    return json.dumps({"ok": False, "error": last_err})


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


def download_media(
    url: str,
    output_dir: str,
    mode: str = "mp4",
    quality: str = "1080p",
    callback=None,
    task_id: str = "",
) -> str:
    os.makedirs(output_dir, exist_ok=True)
    last_pct = [-1]
    stage_offset = [0]
    stage_span = [100]

    def progress_hook(d):
        if callback is None:
            return
        status = d.get("status")
        if status == "downloading":
            total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
            downloaded = d.get("downloaded_bytes") or 0
            raw_pct = int((downloaded * 100) / total) if total > 0 else 20
            scaled = stage_offset[0] + int((max(1, min(98, raw_pct)) * stage_span[0]) / 100)
            scaled = max(1, min(98, scaled))
            if scaled != last_pct[0]:
                last_pct[0] = scaled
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

    if mode == "mp3":
        client_profiles = [
            {"youtube": {"player_client": ["android_vr"]}},
            {"youtube": {"player_client": ["tv_simply"]}},
            {"youtube": {"player_client": ["mediaconnect"]}},
            {"youtube": {"player_client": ["tv"]}},
            {"youtube": {"player_client": ["web_safari"]}},
            {"youtube": {"player_client": ["ios"]}},
            {"youtube": {"player_client": ["android"]}},
            {},
        ]
    else:
        client_profiles = [
            {"youtube": {"player_client": ["web_safari"]}},
            {"youtube": {"player_client": ["android_vr"]}},
            {"youtube": {"player_client": ["tv_simply"]}},
            {"youtube": {"player_client": ["web_embedded"]}},
            {"youtube": {"player_client": ["mediaconnect"]}},
            {"youtube": {"player_client": ["ios"]}},
            {"youtube": {"player_client": ["tv"]}},
            {"youtube": {"player_client": ["android"]}},
            {"youtube": {"player_client": ["mweb"]}},
            {},
        ]

    single_fmt = _format_selector(mode, quality)
    max_h = _max_height_from_quality(quality)
    last_error = "Extraction failed"

    for ex_args in client_profiles:
        # Step A: Try single-file muxed / HLS download (or audio-only for mp3)
        stage_offset[0] = 0
        stage_span[0] = 100
        opts = {
            "quiet": True,
            "no_warnings": True,
            "noplaylist": True,
            "cachedir": False,
            "format": single_fmt,
            "restrictfilenames": True,
            "retries": 3,
            "fragment_retries": 3,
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
            last_error = str(exc)

        # Step B (Video only): Download separate avc1 MP4 video + m4a audio for native MediaMuxer
        if mode != "mp3":
            try:
                probe_opts = {
                    "quiet": True,
                    "no_warnings": True,
                    "noplaylist": True,
                    "skip_download": True,
                    "cachedir": False,
                }
                if ex_args:
                    probe_opts["extractor_args"] = ex_args

                with yt_dlp.YoutubeDL(probe_opts) as ydl:
                    info = ydl.extract_info(url, download=False)
                pair = _pick_dash_pair((info or {}).get("formats") or [], max_h) if info else None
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
                            "retries": 3,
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
                                "retries": 3,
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
                last_error = str(exc)

    candidates = _collect_direct_candidates(url, mode, quality)
    payload = {"ok": False, "error": last_error}
    if candidates:
        payload["fallbackCandidates"] = candidates
    return json.dumps(payload)
