"""Compute MAP from complete rankings and independently assigned URL labels."""
import argparse
import csv
import io
import os
import statistics
from datetime import datetime, timezone
from pathlib import Path

import httpx
from pydantic import BaseModel, Field, TypeAdapter

from web.backend import DocumentURL, HttpSearch, QueryText


class Judgment(BaseModel):
    query: QueryText
    relevant: set[DocumentURL] = Field(min_length=1)


def label_path() -> Path:
    return Path(os.getenv("MAP_LABELS") or "data/labels.json")


def load_labels(path: Path) -> list[Judgment]:
    labels = TypeAdapter(list[Judgment]).validate_json(path.read_text(encoding="utf-8-sig"))
    if not labels or len({item.query for item in labels}) != len(labels):
        raise ValueError("Bộ nhãn cần có ít nhất một truy vấn và không được trùng truy vấn.")
    return labels


def ranking(backend, query, size=50):
    page, count, total = 1, 0, None
    while True:
        response = backend.search(query, page, size)
        if total is None:
            total = response.total
        expected = min(size, total - count)
        if response.total != total or len(response.results) != expected:
            raise ValueError(f"Phân trang không nhất quán ở truy vấn {query!r}, trang {page}.")
        for hit in response.results:
            yield hit.url
        count += expected
        if count == total:
            break
        page += 1


def score(urls, relevant):
    remaining = set(relevant)
    if not remaining:
        raise ValueError("Mỗi truy vấn cần ít nhất một URL liên quan.")
    total = len(remaining)
    ranks = []
    returned = 0
    for returned, url in enumerate(urls, 1):
        if url in remaining:
            remaining.remove(url)
            ranks.append(returned)
    ap = sum(i / rank for i, rank in enumerate(ranks, 1)) / total
    return dict(relevant=total, returned=returned, ranks=ranks, ap=ap)


def evaluate(backend, labels):
    rows = []
    for item in labels:
        metrics = score(ranking(backend, item.query), item.relevant)
        rows.append(dict(query=item.query, **metrics))
    return dict(rows=rows, map=statistics.mean(row["ap"] for row in rows),
                measured_at=datetime.now(timezone.utc).isoformat(timespec="seconds"))


def as_csv(report):
    stream = io.StringIO(newline="")
    writer = csv.writer(stream)
    writer.writerow(["Truy vấn", "URL liên quan", "Kết quả", "Hạng liên quan", "AP"])
    for row in report["rows"]:
        query = row["query"]
        if query.startswith(("=", "+", "-", "@")):
            query = "'" + query
        writer.writerow([query, row["relevant"], row["returned"],
                         " ".join(map(str, row["ranks"])), f'{row["ap"]:.6f}'])
    writer.writerow(["MAP", "", "", "", f'{report["map"]:.6f}'])
    return stream.getvalue()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--api", help="URL cơ sở API web, phân trang từ 1")
    parser.add_argument("--labels", type=Path, default=label_path())
    parser.add_argument("--csv", type=Path)
    args = parser.parse_args()
    if args.csv and args.csv.resolve() == args.labels.resolve():
        parser.error("Chọn đường dẫn CSV khác với tệp nhãn.")
    try:
        with httpx.Client(timeout=10) as client:
            backend = HttpSearch(client, args.api) if args.api else HttpSearch.configured(client)
            if backend is None:
                parser.error("Cần đặt SEARCH_BASE_URL hoặc truyền --api.")
            report = evaluate(backend, load_labels(args.labels))
        table = as_csv(report)
        if args.csv:
            args.csv.write_text(table, encoding="utf-8-sig", newline="")
        print(table, end="")
    except (OSError, ValueError, httpx.HTTPError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
