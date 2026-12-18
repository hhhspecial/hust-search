import json
import tempfile
import unittest
from pathlib import Path

from scrapy.exceptions import DropItem

from hust_crawler.hashing import content_hash
from hust_crawler.pipelines import RawJsonlPipeline
from hust_crawler.spiders.hust_spider import in_scope
from hust_crawler.urlnorm import normalize


class UrlNormTest(unittest.TestCase):
    def test_rules(self):
        self.assertEqual(normalize("https://www.hust.edu.vn/p/?utm_id=1&b=2&a=1#x"), "https://hust.edu.vn/p?a=1&b=2")
        self.assertEqual(normalize("HTTP://A.hust.edu.vn:80/x"), "http://a.hust.edu.vn/x")

    def test_invalid(self):
        for bad in ("mailto:a@b.c", "javascript:void(0)", "http://a.hust.edu.vn:abc/x", "http://[abc/"):
            self.assertIsNone(normalize(bad))


class InScopeTest(unittest.TestCase):
    def test_allows_hust_hosts(self):
        for url in ("https://hust.edu.vn/a", "https://ctt.hust.edu.vn/b.pdf", "http://a.b.hust.edu.vn/c?id=1"):
            self.assertTrue(in_scope(url), url)

    def test_rejects_foreign_hosts(self):
        for url in ("https://example.com/a", "https://evilhust.edu.vn/a", "https://hust.edu.vn.evil.com/a"):
            self.assertFalse(in_scope(url), url)

    def test_rejects_denied_host(self):
        self.assertFalse(in_scope("https://csv.hust.edu.vn/a"))

    def test_rejects_skipped_paths_extensions_and_queries(self):
        for url in ("https://hust.edu.vn/admin/x", "https://hust.edu.vn/a.jpg", "https://hust.edu.vn/a?sort=1"):
            self.assertFalse(in_scope(url), url)


class HashTest(unittest.TestCase):
    def test_html_ignores_hidden_parts(self):
        a = b"<html><head><script>t=1</script><style>a{}</style></head><body><!--c1-->Xin chao</body></html>"
        b = b"<html><head><script>t=2</script><style>b{}</style></head><body><!--c2-->Xin chao</body></html>"
        self.assertEqual(content_hash(a, "html"), content_hash(b, "html"))

    def test_comment_outside_root_does_not_crash(self):
        a = b"<!-- a --><html><body>Xin chao</body></html><!-- z -->"
        b = b"<!-- b --><html><body>Xin chao</body></html>"
        self.assertEqual(content_hash(a, "html"), content_hash(b, "html"))

    def test_drupal_per_request_tokens_ignored(self):
        page = (b'<html><body><div class="view v view-dom-id-%s">Tin</div>'
                b'<form><input type="hidden" name="form_build_id" value="%s"></form>'
                b'<div class="views_slideshow_cycle_main">%s</div></body></html>')
        a = page % (b"aaa111", b"tok1", b"anh 1")
        b = page % (b"bbb222", b"tok2", b"anh 2")
        self.assertEqual(content_hash(a, "html"), content_hash(b, "html"))
        c = page.replace(b"Tin", b"Tin khac") % (b"aaa111", b"tok1", b"anh 1")
        self.assertNotEqual(content_hash(a, "html"), content_hash(c, "html"))

    def test_class_containing_slideshow_word_is_not_dropped(self):
        page = b'<html><body class="front page-slideshow"><p>%s</p><div class="slideshow-news">%s</div></body></html>'
        self.assertNotEqual(content_hash(page % (b"Tin A", b"x"), "html"), content_hash(page % (b"Tin B", b"x"), "html"))
        self.assertNotEqual(content_hash(page % (b"a", b"Tin 1"), "html"), content_hash(page % (b"a", b"Tin 2"), "html"))

    def test_aspnet_viewstate_and_captcha_ignored(self):
        page = (b'<html><body>Dang nhap<input type="hidden" name="__VIEWSTATE" value="%s">'
                b'<input type="hidden" name="__EVENTVALIDATION" value="%s">'
                b'<img src="/DXB.axd?DXCache=%s"></body></html>')
        self.assertEqual(content_hash(page % (b"a", b"b", b"c"), "html"),
                         content_hash(page % (b"x", b"y", b"z"), "html"))

    def test_nukeviet_cron_pixel_ignored(self):
        page = b'<html><body>Tin<img alt="cron" src="/index.php?second=cronjobs&amp;p=%s" width="1"></body></html>'
        self.assertEqual(content_hash(page % b"abc", "html"), content_hash(page % b"xyz", "html"))

    def test_stylesheet_cache_buster_ignored(self):
        page = b'<html><head><link rel="stylesheet" href="/a-%s.css"></head><body>Tin</body></html>'
        self.assertEqual(content_hash(page % b"1", "html"), content_hash(page % b"2", "html"))

    def test_html_visible_text_changes_hash(self):
        a = b"<html><body>Xin chao</body></html>"
        b = b"<html><body>Tam biet</body></html>"
        self.assertNotEqual(content_hash(a, "html"), content_hash(b, "html"))

    def test_file_hashes_bytes(self):
        self.assertNotEqual(content_hash(b"a", "pdf"), content_hash(b"b", "pdf"))


class PipelineTest(unittest.TestCase):
    def run_once(self, data_dir, items):
        pipe = RawJsonlPipeline(data_dir)
        pipe.open_spider()
        out = [pipe.process_item(dict(i, _body=b"x")) for i in items]
        pipe.close_spider()
        return [o["status"] for o in out]

    @staticmethod
    def item(url, hash_, links=()):
        return {"url": url, "type": "html", "file": None, "hash": hash_, "crawled_at": "t",
                "status": "new", "links": [{"url": t, "anchor": "a"} for t in links]}

    @staticmethod
    def read(path):
        return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]

    def test_upsert_keeps_one_row_per_url(self):
        with tempfile.TemporaryDirectory() as d:
            self.assertEqual(self.run_once(d, [self.item("a", "1"), self.item("b", "1")]), ["new", "new"])
            self.assertEqual(self.run_once(d, [self.item("a", "1"), self.item("b", "2")]), ["unchanged", "updated"])
            self.assertEqual(self.run_once(d, [self.item("c", "3")]), ["new"])
            rows = {r["url"]: r["hash"] for r in self.read(Path(d) / "raw.jsonl")}
            self.assertEqual(rows, {"a": "1", "b": "2", "c": "3"})

    def test_links_written_even_when_page_unchanged(self):
        with tempfile.TemporaryDirectory() as d:
            self.run_once(d, [self.item("a", "1", ["b"])])
            self.assertEqual(self.run_once(d, [self.item("a", "1", ["b"])]), ["unchanged"])
            self.assertEqual(self.read(Path(d) / "links.jsonl"),
                             [{"source": "a", "target": "b", "anchor": "a"}])

    def test_unseen_pages_keep_their_edges_and_row(self):
        with tempfile.TemporaryDirectory() as d:
            self.run_once(d, [self.item("a", "1", ["b"]), self.item("c", "1", ["a"])])
            self.run_once(d, [self.item("a", "1", ["b"])])  # c không được gặp lần này
            edges = self.read(Path(d) / "links.jsonl")
            self.assertEqual({(e["source"], e["target"]) for e in edges}, {("a", "b"), ("c", "a")})
            self.assertEqual({r["url"] for r in self.read(Path(d) / "raw.jsonl")}, {"a", "c"})

    def test_corrupt_line_in_old_raw_is_skipped(self):
        with tempfile.TemporaryDirectory() as d:
            self.run_once(d, [self.item("a", "1")])
            raw = Path(d) / "raw.jsonl"
            raw.write_text(raw.read_text(encoding="utf-8") + '{"url": "b", "ha\n\n', encoding="utf-8")
            self.assertEqual(self.run_once(d, [self.item("a", "1"), self.item("b", "2")]), ["unchanged", "new"])

    def test_checkpoint_writes_before_close(self):
        with tempfile.TemporaryDirectory() as d:
            pipe = RawJsonlPipeline(d)
            pipe.CHECKPOINT_EVERY = 2
            pipe.open_spider()
            for url in ("a", "b"):
                pipe.process_item(dict(self.item(url, "1", ["x"]), _body=b"x"))
            # chưa close_spider (mô phỏng bị ngắt): dữ liệu đã nằm trên đĩa
            self.assertEqual({r["url"] for r in self.read(Path(d) / "raw.jsonl")}, {"a", "b"})
            self.assertEqual(len(self.read(Path(d) / "links.jsonl")), 2)

    def test_duplicate_url_in_one_run_is_dropped(self):
        with tempfile.TemporaryDirectory() as d:
            pipe = RawJsonlPipeline(d)
            pipe.open_spider()
            pipe.process_item(dict(self.item("a", "1"), _body=b"x"))
            with self.assertRaises(DropItem):
                pipe.process_item(dict(self.item("a", "2"), _body=b"y"))

    def test_output_uses_lf_and_leaves_no_tmp_files(self):
        with tempfile.TemporaryDirectory() as d:
            self.run_once(d, [self.item("a", "1", ["b"])])
            for name in ("raw.jsonl", "links.jsonl"):
                self.assertNotIn(b"\r", (Path(d) / name).read_bytes())
            self.assertEqual(list(Path(d).rglob("*.tmp")), [])
            self.assertEqual([p.name for p in (Path(d) / "files").iterdir()], ["1.html"])


if __name__ == "__main__":
    unittest.main()
