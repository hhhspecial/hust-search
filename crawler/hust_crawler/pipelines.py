import json
import os
from pathlib import Path

from scrapy.exceptions import DropItem


class RawJsonlPipeline:
    """Lưu tệp vào data/files/ và upsert theo url vào data/raw.jsonl."""

    def __init__(self, data_dir):
        self.data_dir = Path(data_dir)
        self.files_dir = self.data_dir / "files"
        self.raw_path = self.data_dir / "raw.jsonl"
        self.records = {}  # url -> bản ghi mới nhất
        self.seen = set()  # url đã gặp trong lần chạy này
        self.links_path = self.data_dir / "links.jsonl"
        self.links_tmp = self.links_path.with_suffix(".jsonl.tmp")

    @classmethod
    def from_crawler(cls, crawler):
        return cls(crawler.settings["DATA_DIR"])

    def open_spider(self, spider=None):
        self.files_dir.mkdir(parents=True, exist_ok=True)
        if self.raw_path.exists():
            with open(self.raw_path, encoding="utf-8") as f:
                for line in f:
                    record = json.loads(line)
                    self.records[record["url"]] = record
        self.links_out = open(self.links_tmp, "w", encoding="utf-8")

    def close_spider(self, spider=None):
        self.links_out.close()
        os.replace(self.links_tmp, self.links_path)
        tmp = self.raw_path.with_suffix(".jsonl.tmp")
        with open(tmp, "w", encoding="utf-8") as f:
            for record in self.records.values():
                f.write(json.dumps(record, ensure_ascii=False) + "\n")
        os.replace(tmp, self.raw_path)  # ghi nguyên tử, không để lại file dở khi lỗi

    def process_item(self, item, spider=None):
        body = item.pop("_body")  # bỏ trước khi có thể DropItem để log không chứa nội dung tệp
        if item["url"] in self.seen:
            raise DropItem(f"trùng url {item['url']}")
        self.seen.add(item["url"])
        old = self.records.get(item["url"])
        item["status"] = "new" if old is None else "unchanged" if old["hash"] == item["hash"] else "updated"
        name = f"{item['hash']}.{item['type']}"
        path = self.files_dir / name
        if not path.exists():
            path.write_bytes(body)
        item["file"] = f"data/files/{name}"
        self.records[item["url"]] = item  # upsert: thêm mới hoặc thay bản ghi cũ
        for link in item["links"]:  # mọi cạnh của phiên này, kể cả trang không đổi
            edge = {"source": item["url"], "target": link["url"], "anchor": link["anchor"]}
            self.links_out.write(json.dumps(edge, ensure_ascii=False) + "\n")
        return item
