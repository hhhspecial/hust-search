import hashlib
import json
import unicodedata
from collections import defaultdict
from pathlib import Path

import requests
import trafilatura

TIKA_URL = "http://localhost:9998/tika"
BAD_ANCHORS = {"xem thêm", "tại đây", "chi tiết", "xem chi tiết", "đọc tiếp"}


def load_records(path):
    records = {}                               # khóa là url, giá trị là cả bản ghi
    with open(path, encoding="utf-8") as f:
        for line in f:
            if not line.strip():
                continue
            record = json.loads(line)
            records[record["url"]] = record    # trùng url thì dòng sau đè dòng trước
    return records


def read_html(path):
    html = Path(path).read_bytes()
    body = trafilatura.extract(html, include_comments=False)
    meta = trafilatura.extract_metadata(html)
    title = meta.title if meta else None
    return title or "", body or ""


def read_file(path):
    # PDF/DOC/DOCX: gửi tệp cho Tika Server, nhận lại chữ thuần
    with open(path, "rb") as f:
        response = requests.put(
            TIKA_URL,
            data=f,
            headers={"Accept": "text/plain; charset=UTF-8"},
            timeout=120,
        )
    response.raise_for_status()                # báo lỗi nếu Tika không đọc được
    response.encoding = "utf-8"
    return "", response.text                   # PDF không có tiêu đề, dùng anchor thay


def strip_scheme(url):
    # target có thể là http trong khi trang thật là https, nên so sánh bỏ qua scheme
    return url.split("://", 1)[-1]


def collect_anchors(records):
    anchors = defaultdict(set)                 # url đích (không scheme) -> tập anchor
    for r in records.values():
        for link in r["links"]:
            text = " ".join(link["anchor"].split())
            if not text or text.lower() in BAD_ANCHORS:
                continue
            if text.startswith(("http://", "https://")):    # anchor chỉ là địa chỉ
                continue
            if strip_scheme(link["url"]) == strip_scheme(r["url"]):
                continue                                    # link tự trỏ về mình
            anchors[strip_scheme(link["url"])].add(text)
    return anchors


def clean(text):
    text = unicodedata.normalize("NFC", text)
    return " ".join(text.split())


def build_pages(records, anchors):
    pages = []
    seen_body = set()                          # hash của CHỮ đã gặp (tự băm, không dùng hash của crawler)
    errors = 0
    for url, r in records.items():
        try:
            if r["type"] == "html":
                title, body = read_html(r["file"])
            else:
                title, body = read_file(r["file"])
        except Exception as e:                 # một tệp hỏng không làm dừng cả chương trình
            print("Lỗi:", url, e)
            errors += 1
            continue

        body = clean(body)
        if not body:                           # trang rỗng
            continue
        body_hash = hashlib.sha256(body.encode("utf-8")).hexdigest()
        if body_hash in seen_body:             # hai url khác nhau nhưng chữ giống hệt
            continue
        seen_body.add(body_hash)

        anchor = sorted({clean(a) for a in anchors.get(strip_scheme(url), [])})
        pages.append({
            "url": url,
            "type": r["type"],
            "title": clean(title) or (anchor[0] if anchor else url),
            "body": body,
            "anchor": anchor,
            "hash": r["hash"],
            "crawled_at": r["crawled_at"],
        })
    print("Số tệp lỗi:", errors)
    return pages


def save_pages(pages, path):
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        for page in pages:
            f.write(json.dumps(page, ensure_ascii=False) + "\n")


if __name__ == "__main__":
    records = load_records("data/raw.jsonl")
    anchors = collect_anchors(records)
    pages = build_pages(records, anchors)
    save_pages(pages, "data/pages.jsonl")
    print("Đã ghi", len(pages), "trang")