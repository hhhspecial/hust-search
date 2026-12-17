from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit

TRACKING_PARAMS = {"fbclid", "gclid"}


def _is_tracking(key):
    return key.startswith("utm_") or key in TRACKING_PARAMS


def normalize(url):
    """Chuẩn hóa URL; trả None nếu không phải http(s) hoặc sai định dạng."""
    try:
        parts = urlsplit(url.strip())
        if parts.scheme not in ("http", "https") or not parts.hostname:
            return None
        host = parts.hostname.lower().removeprefix("www.")  # www.hust.edu.vn không phân giải DNS
        default_port = 443 if parts.scheme == "https" else 80
        netloc = host if parts.port in (None, default_port) else f"{host}:{parts.port}"
    except ValueError:
        return None
    path = parts.path.rstrip("/")
    query = urlencode(sorted(
        (k, v) for k, v in parse_qsl(parts.query, keep_blank_values=True) if not _is_tracking(k)
    ))
    return urlunsplit((parts.scheme, netloc, path, query, ""))
