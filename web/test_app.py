import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from unicodedata import normalize

import httpx
from fastapi.testclient import TestClient

from web.app import app
from web.backend import HttpSearch


class WebTests(unittest.TestCase):
    def setUp(self):
        directory = self.enterContext(tempfile.TemporaryDirectory())
        self.path = Path(directory) / "labels.json"
        self.enterContext(patch.dict(os.environ, SEARCH_BASE_URL="", MAP_LABELS=str(self.path)))
        self.browser = self.enterContext(TestClient(app))

    def connect(self, handler, first_page=1):
        client = self.enterContext(httpx.Client(transport=httpx.MockTransport(handler)))
        app.state.backend = HttpSearch(client, "http://service.test/v1/", first_page)

    def test_pages(self):
        for path in ("/", "/report", "/slides", "/openapi.json", "/campus.svg"):
            with self.subTest(path=path):
                self.assertEqual(self.browser.get(path).status_code, 200)

    def test_missing_backend(self):
        for path in ("search?query=q", "suggest?prefix=q", "evaluation", "evaluation.csv"):
            response = self.browser.get("/api/" + path)
            self.assertEqual(response.status_code, 503)
            self.assertIn("SEARCH_BASE_URL", response.text)

    def test_validation(self):
        for params in ({}, {"query": " "}, {"query": "x" * 257}, {"query": "q", "page": 0},
                       {"query": "q", "size": 101}, {"query": "q", "size": 0}):
            with self.subTest(params=params):
                self.assertEqual(self.browser.get("/api/search", params=params).status_code, 422)
        self.assertEqual(self.browser.get("/api/suggest?prefix=%20").status_code, 422)

    def test_query_and_page_translation(self):
        def handler(request):
            self.assertEqual(request.url.path, "/v1/search")
            self.assertEqual(dict(request.url.params), {"query": "ế", "page": "1", "size": "3"})
            return httpx.Response(200, json={"total": 0, "results": [], "didYouMean": "ê"})

        self.connect(handler, first_page=0)
        params = {"query": normalize("NFD", " ế "), "size": 3, "page": 2}
        self.assertEqual(self.browser.get("/api/search", params=params).json()["didYouMean"], "ê")

    def test_suggestions(self):
        def handler(request):
            self.assertEqual(request.url.path, "/v1/suggest")
            return httpx.Response(200, json=[request.url.params["prefix"]])

        self.connect(handler)
        self.assertEqual(self.browser.get("/api/suggest?prefix=q").json(), ["q"])

    def test_invalid_response(self):
        hit = {"url": "javascript:alert(1)", "title": "", "snippet": "", "score": 1}
        self.connect(lambda req: httpx.Response(200, json={"total": 1, "results": [hit]}))
        self.assertEqual(self.browser.get("/api/search?query=q").status_code, 502)
        self.assertEqual(self.browser.get("/api/suggest?prefix=q").status_code, 502)

    def test_timeout(self):
        def timeout(request):
            raise httpx.ReadTimeout("timeout")

        self.connect(timeout)
        self.assertEqual(self.browser.get("/api/search?query=q").status_code, 504)

    def test_missing_or_invalid_labels(self):
        self.connect(lambda req: self.fail("Invalid labels must not trigger a search"))
        self.assertEqual(self.browser.get("/api/evaluation").status_code, 503)
        self.path.write_text("[]", encoding="utf-8")
        self.assertEqual(self.browser.get("/api/evaluation.csv").status_code, 503)

    def test_one_run_for_json_and_csv(self):
        calls = []
        url = "https://document.test"

        def handler(request):
            calls.append(request)
            hit = {"url": url, "title": "", "snippet": "", "score": 1}
            return httpx.Response(200, json={"total": 1, "results": [hit]})

        self.connect(handler)
        self.path.write_text(json.dumps([{"query": "q", "relevant": [url]}]), encoding="utf-8")
        self.assertEqual(self.browser.get("/api/evaluation").json()["map"], 1)
        csv = self.browser.get("/api/evaluation.csv")
        self.assertIn("map.csv", csv.headers["content-disposition"])
        self.assertIn("MAP,,,,1.000000", csv.text)
        self.assertEqual(len(calls), 1)
        self.path.unlink()
        self.assertEqual(self.browser.get("/api/evaluation").status_code, 503)
