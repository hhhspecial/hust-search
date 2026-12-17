import re
from datetime import datetime
from os.path import splitext
from urllib.parse import parse_qsl, urlsplit

import scrapy
from scrapy.http import TextResponse

from hust_crawler.hashing import content_hash
from hust_crawler.urlnorm import normalize

HTML_TYPES = {"text/html", "application/xhtml+xml"}
DOC_MIME = {
    "application/pdf": "pdf",
    "application/msword": "doc",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document": "docx",
}
DOC_EXT = {".pdf": "pdf", ".doc": "doc", ".docx": "docx"}
SKIP_EXT = re.compile(r"\.(jpe?g|png|gif|svg|ico|webp|css|js|mp3|mp4|avi|zip|rar|7z|xlsx?|pptx?)$", re.I)
SKIP_PATH = re.compile(
    r"^/(admin|users|install|statistics|data|includes|modules|login)(/|$)"
    r"|/(composer\.json|web\.config|robots\.php)$",
    re.I,
)
SKIP_QUERY_KEYS = {"sort", "search"}
# robots.txt trả 5xx; RFC 9309 coi là cấm hoàn toàn nhưng Scrapy mặc định cho phép, nên bỏ qua cả miền
DENY_HOSTS = {"csv.hust.edu.vn"}


def in_scope(url):
    parts = urlsplit(url)
    host = parts.hostname or ""
    if host != "hust.edu.vn" and not host.endswith(".hust.edu.vn"):
        return False
    if host in DENY_HOSTS:
        return False
    if SKIP_PATH.search(parts.path) or SKIP_EXT.search(parts.path):
        return False
    return not any(k in SKIP_QUERY_KEYS for k, _ in parse_qsl(parts.query))


class HustSpider(scrapy.Spider):
    name = "hust_spider"
    allowed_domains = ["hust.edu.vn"]
    start_urls = [
        "https://hust.edu.vn",
        "https://ctt.hust.edu.vn",
        "https://ctsv.hust.edu.vn",
    ]

    def parse(self, response):
        url = normalize(response.url)
        doc_type = self._doc_type(response)
        if url is None or doc_type is None:
            return
        links = []
        if doc_type == "html" and isinstance(response, TextResponse):
            links = self._extract_links(response)
            for link in links:
                ext = splitext(urlsplit(link["url"]).path)[1].lower()
                # ưu tiên tệp đính kèm để mẫu nhỏ vẫn có PDF/DOC/DOCX
                yield scrapy.Request(link["url"], callback=self.parse, priority=10 if ext in DOC_EXT else 0)
        yield {
            "url": url,
            "type": doc_type,
            "file": None,
            "links": links,
            "hash": content_hash(response.body, doc_type),
            "crawled_at": datetime.now().astimezone().isoformat(timespec="seconds"),
            "status": "new",
            "_body": response.body,
        }

    def _doc_type(self, response):
        mime = response.headers.get("Content-Type", b"").decode("latin-1").split(";")[0].strip().lower()
        if mime in HTML_TYPES:
            return "html"
        if mime in DOC_MIME:
            return DOC_MIME[mime]
        if mime in ("", "application/octet-stream"):
            return DOC_EXT.get(splitext(urlsplit(response.url).path)[1].lower())
        return None

    def _extract_links(self, response):
        links, seen = [], set()
        for a in response.css("a[href]"):
            target = normalize(response.urljoin(a.attrib["href"]))
            if target is None or not in_scope(target):
                continue
            anchor = " ".join(" ".join(a.xpath(".//text()").getall()).split())
            anchor = anchor or a.attrib.get("title") or a.xpath(".//img/@alt").get() or ""
            if (target, anchor) not in seen:
                seen.add((target, anchor))
                links.append({"url": target, "anchor": anchor})
        return links
