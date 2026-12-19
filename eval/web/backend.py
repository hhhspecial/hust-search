"""HTTP adapter for the two functions in docs/contract.md."""
import os
import unicodedata
from typing import Annotated
from urllib.parse import urlsplit

import httpx
from pydantic import AfterValidator, BaseModel, Field, FiniteFloat, TypeAdapter


def clean(text: str) -> str:
    text = unicodedata.normalize("NFC", text.strip())
    if not 1 <= len(text) <= 256:
        raise ValueError("Cần nhập từ 1 đến 256 ký tự.")
    return text


def check_url(url: str) -> str:
    parts = urlsplit(url)
    if parts.scheme not in ("http", "https") or not parts.hostname or url.strip() != url:
        raise ValueError("URL phải dùng HTTP hoặc HTTPS.")
    return url  # Keep the exact URL as the document key.


DocumentURL = Annotated[str, AfterValidator(check_url)]
QueryText = Annotated[str, AfterValidator(clean)]
suggestions = TypeAdapter(list[QueryText])


class Hit(BaseModel):
    url: DocumentURL
    title: str
    snippet: str
    score: FiniteFloat


class Results(BaseModel):
    total: int = Field(ge=0, strict=True)
    didYouMean: str | None = None
    results: list[Hit]


class HttpSearch:
    def __init__(self, client: httpx.Client, base_url: str, first_page: int = 1):
        self.client = client
        self.base = check_url(base_url).rstrip("/")
        if first_page not in (0, 1):
            raise ValueError("SEARCH_PAGE_BASE chỉ nhận 0 hoặc 1.")
        self.first_page = first_page

    @classmethod
    def configured(cls, client: httpx.Client):
        url = os.getenv("SEARCH_BASE_URL", "").strip()
        if not url:
            return None
        return cls(client, url, int(os.getenv("SEARCH_PAGE_BASE", "1")))

    def _get(self, path, **params):
        response = self.client.get(f"{self.base}/{path}", params=params)
        response.raise_for_status()
        return response.json()

    def search(self, query: str, page: int, size: int) -> Results:
        result = self._get("search", query=query, page=page - 1 + self.first_page, size=size)
        return Results.model_validate(result)

    def suggest(self, prefix: str) -> list[str]:
        return suggestions.validate_python(self._get("suggest", prefix=prefix))
