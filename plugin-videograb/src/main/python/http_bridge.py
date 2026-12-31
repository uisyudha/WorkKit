import json
import urllib.error
import urllib.request


def http_request_bridge(url: str, method: str, headers_json: str, body_str: str | None) -> str:
    headers = {}
    if headers_json:
        try:
            raw_headers = json.loads(headers_json)
            if isinstance(raw_headers, dict):
                for k, v in raw_headers.items():
                    if k and v is not None and str(v) != "":
                        headers[str(k)] = str(v)
        except Exception:
            pass

    data = body_str.encode("utf-8") if body_str is not None else None
    req = urllib.request.Request(
        url=url.strip(),
        data=data,
        headers=headers,
        method=method.upper().strip() or "GET",
    )
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            return json.dumps({
                "status": int(resp.status),
                "statusText": str(getattr(resp, "reason", "") or "OK"),
                "body": raw,
            })
    except urllib.error.HTTPError as err:
        raw = ""
        try:
            raw = err.read().decode("utf-8", errors="replace")
        except Exception:
            pass
        return json.dumps({
            "status": int(err.code),
            "statusText": str(err.reason or "HTTP Error"),
            "body": raw,
        })
    except Exception as err:
        return json.dumps({
            "status": 502,
            "statusText": "Network Error",
            "error": str(err),
        })
