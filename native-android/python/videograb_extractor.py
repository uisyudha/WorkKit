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


def _format_selector(mode: str, quality: str, force_prog_18: bool = False) -> str:
    if mode == "mp3":
        return "bestaudio[ext=m4a]/bestaudio[ext=mp3]/bestaudio/best"
    if force_prog_18:
        return "18/best[ext=mp4]/best"
    if "720" in quality:
        return "best[height<=720][ext=mp4]/best[ext=mp4]/best[height<=720]/best"
    if "1080" in quality:
        return "best[height<=1080][ext=mp4]/best[ext=mp4]/best[height<=1080]/best"
    return "best[ext=mp4]/best"


def _guess_mime(filename: str, mode: str) -> str:
    ext = os.path.splitext(filename)[1].lower()
    if ext == ".m4a":
        return "audio/mp4"
    if ext == ".mp3":
        return "audio/mpeg"
    if ext == ".webm" and mode == "mp3":
        return "audio/webm"
    return mimetypes.guess_type(filename)[0] or ("audio/mp4" if mode == "mp3" else "video/mp4")


def _extract_direct_stream_candidate(url: str, mode: str, quality: str):
    """Best-effort extract_info(download=False) across non-PO-token clients for Java fallback."""
    client_profiles = [
        {"youtube": {"player_client": ["tv", "web_safari", "mweb"]}},
        {"youtube": {"player_client": ["android_sdkless", "mediaconnect"]}},
        {},
        {"youtube": {"player_client": ["android_vr"]}},
    ]
    for ex_args in client_profiles:
        opts = {
            "quiet": True,
            "no_warnings": True,
            "noplaylist": True,
            "skip_download": True,
            "format": _format_selector(mode, quality, force_prog_18=(mode != "mp3")),
        }
        if ex_args:
            opts["extractor_args"] = ex_args
        try:
            with yt_dlp.YoutubeDL(opts) as ydl:
                info = ydl.extract_info(url, download=False)
                if not info:
                    continue
                stream_url = info.get("url")
                headers = info.get("http_headers") or {}
                if not stream_url and isinstance(info.get("requested_formats"), list):
                    for fmt in info["requested_formats"]:
                        if fmt.get("url"):
                            stream_url = fmt["url"]
                            headers = fmt.get("http_headers") or headers
                            break
                if stream_url:
                    ext = info.get("ext") or ("m4a" if mode == "mp3" else "mp4")
                    title = info.get("title") or "WorkKit Media"
                    vid_id = info.get("id") or "media"
                    filename = f"{_safe_filename(title)}_{vid_id}.{ext}"
                    return {
                        "streamUrl": stream_url,
                        "headers": headers,
                        "filename": filename,
                        "title": title,
                        "mimeType": _guess_mime(filename, mode),
                    }
        except Exception:
            continue
    return None


def inspect_url(url: str) -> str:
    client_profiles = [
        {},
        {"youtube": {"player_client": ["tv", "web_safari", "mweb"]}},
        {"youtube": {"player_client": ["android_sdkless", "android_vr"]}},
    ]
    last_err = "No media metadata found"
    for ex_args in client_profiles:
        opts = {
            "quiet": True,
            "no_warnings": True,
            "noplaylist": True,
            "skip_download": True,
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

    def progress_hook(d):
        if callback is None:
            return
        status = d.get("status")
        if status == "downloading":
            total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
            downloaded = d.get("downloaded_bytes") or 0
            pct = int((downloaded * 100) / total) if total > 0 else 15
            pct = max(1, min(98, pct))
            if pct != last_pct[0]:
                last_pct[0] = pct
                try:
                    callback.emitProgress(task_id, pct, int(downloaded), int(total))
                except Exception:
                    pass
        elif status == "finished":
            try:
                total = int(d.get("total_bytes") or d.get("downloaded_bytes") or 0)
                callback.emitProgress(task_id, 99, total, total)
            except Exception:
                pass

    attempts = [
        {"extractor_args": {"youtube": {"player_client": ["tv", "web_safari", "mweb"]}}, "prog18": False},
        {"extractor_args": {}, "prog18": False},
        {"extractor_args": {"youtube": {"player_client": ["android_sdkless", "mediaconnect"]}}, "prog18": False},
        {"extractor_args": {"youtube": {"player_client": ["android_vr", "android"]}}, "prog18": True},
    ]

    last_error = "Extraction failed"

    for attempt in attempts:
        fmt = _format_selector(mode, quality, force_prog_18=attempt["prog18"])
        opts = {
            "quiet": True,
            "no_warnings": True,
            "noplaylist": True,
            "format": fmt,
            "restrictfilenames": True,
            "retries": 3,
            "fragment_retries": 3,
            "extractor_retries": 2,
            "http_chunk_size": 10485760,
            "outtmpl": os.path.join(output_dir, "%(title).50B_%(id)s.%(ext)s"),
            "progress_hooks": [progress_hook],
        }
        if attempt["extractor_args"]:
            opts["extractor_args"] = attempt["extractor_args"]

        try:
            with yt_dlp.YoutubeDL(opts) as ydl:
                info = ydl.extract_info(url, download=True)
                if not info:
                    continue

                filepath = None
                requested = info.get("requested_downloads")
                if isinstance(requested, list) and len(requested) > 0:
                    filepath = requested[0].get("filepath")
                if not filepath:
                    filepath = ydl.prepare_filename(info)

                if not filepath or not os.path.exists(filepath):
                    continue

                filename = os.path.basename(filepath)
                return json.dumps(
                    {
                        "ok": True,
                        "filePath": filepath,
                        "filename": filename,
                        "title": info.get("title") or filename,
                        "sizeBytes": os.path.getsize(filepath),
                        "mimeType": _guess_mime(filename, mode),
                    }
                )
        except Exception as exc:
            last_error = str(exc)
            continue

    candidate = _extract_direct_stream_candidate(url, mode, quality)
    payload = {"ok": False, "error": last_error}
    if candidate:
        payload["fallbackCandidate"] = candidate
    return json.dumps(payload)
