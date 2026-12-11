import json
import mimetypes
import os
import certifi
import yt_dlp

os.environ["SSL_CERT_FILE"] = certifi.where()
os.environ["REQUESTS_CA_BUNDLE"] = certifi.where()

_YT_EXTRACTOR_ARGS = {
    "youtube": {
        "player_client": ["android_vr", "android", "ios", "web"],
    }
}


def inspect_url(url: str) -> str:
    opts = {
        "quiet": True,
        "no_warnings": True,
        "noplaylist": True,
        "skip_download": True,
        "extractor_args": _YT_EXTRACTOR_ARGS,
    }
    try:
        with yt_dlp.YoutubeDL(opts) as ydl:
            info = ydl.extract_info(url, download=False)
            if not info:
                return json.dumps({"ok": False, "error": "No media metadata found"})

            title = info.get("title") or "WorkKit Media"
            uploader = info.get("uploader") or info.get("channel") or info.get("extractor_key") or "Media"
            ext = info.get("ext") or "mp4"
            filesize = info.get("filesize") or info.get("filesize_approx")
            safe_title = "".join(c if c.isalnum() or c in ("-", "_", ".") else "_" for c in title).strip("_")
            if not safe_title:
                safe_title = "workkit_media"

            return json.dumps(
                {
                    "ok": True,
                    "title": title,
                    "author": uploader,
                    "duration": info.get("duration"),
                    "ext": ext,
                    "contentLength": int(filesize) if filesize else None,
                    "extractor": info.get("extractor_key") or "generic",
                    "filename": safe_title[:60],
                }
            )
    except Exception as exc:
        return json.dumps({"ok": False, "error": str(exc)})


def download_media(
    url: str,
    output_dir: str,
    mode: str = "mp4",
    quality: str = "1080p",
    callback=None,
    task_id: str = "",
) -> str:
    os.makedirs(output_dir, exist_ok=True)

    if mode == "mp3":
        fmt = "bestaudio[ext=m4a]/bestaudio[ext=mp3]/bestaudio/best"
    elif "720" in quality:
        fmt = "best[height<=720][ext=mp4]/best[ext=mp4]/best[height<=720]/best"
    elif "1080" in quality:
        fmt = "best[height<=1080][ext=mp4]/best[ext=mp4]/best[height<=1080]/best"
    else:
        fmt = "best[ext=mp4]/best"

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

    opts = {
        "quiet": True,
        "no_warnings": True,
        "noplaylist": True,
        "format": fmt,
        "restrictfilenames": True,
        "outtmpl": os.path.join(output_dir, "%(title).50B_%(id)s.%(ext)s"),
        "progress_hooks": [progress_hook],
        "extractor_args": _YT_EXTRACTOR_ARGS,
    }

    try:
        with yt_dlp.YoutubeDL(opts) as ydl:
            info = ydl.extract_info(url, download=True)
            if not info:
                return json.dumps({"ok": False, "error": "Extraction returned empty result"})

            filepath = None
            requested = info.get("requested_downloads")
            if isinstance(requested, list) and len(requested) > 0:
                filepath = requested[0].get("filepath")
            if not filepath:
                filepath = ydl.prepare_filename(info)

            if not filepath or not os.path.exists(filepath):
                return json.dumps({"ok": False, "error": "Downloaded media file not found on disk"})

            filename = os.path.basename(filepath)
            ext = os.path.splitext(filename)[1].lower()
            if ext == ".m4a":
                mime = "audio/mp4"
            elif ext == ".mp3":
                mime = "audio/mpeg"
            elif ext == ".webm" and mode == "mp3":
                mime = "audio/webm"
            else:
                mime = mimetypes.guess_type(filename)[0] or ("audio/mp4" if mode == "mp3" else "video/mp4")

            return json.dumps(
                {
                    "ok": True,
                    "filePath": filepath,
                    "filename": filename,
                    "title": info.get("title") or filename,
                    "sizeBytes": os.path.getsize(filepath),
                    "mimeType": mime,
                }
            )
    except Exception as exc:
        return json.dumps({"ok": False, "error": str(exc)})
