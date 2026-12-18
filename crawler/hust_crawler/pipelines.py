import json
import logging
import os
from pathlib import Path

from scrapy.exceptions import DropItem

logger = logging.getLogger(__name__)


class RawJsonlPipeline:
    """Lưu tệp vào data/files/, upsert theo url vào data/raw.jsonl và dựng data/links.jsonl.

    links.jsonl được sinh từ trường `links` của mọi bản ghi trong raw.jsonl (kể cả trang không
    được gặp trong lần chạy này), nên hai file luôn khớp nhau. Cả hai được ghi định kỳ và ở cuối
    qua file tạm + os.replace, để lần chạy bị ngắt đột ngột không mất hết kết quả.
    """

    CHECKPOINT_EVERY = 500

    def __init__(self, data_dir):
        self.data_dir = Path(data_dir)
        self.files_dir = self.data_dir / "files"
        self.raw_path = self.data_dir / "raw.jsonl"
        self.links_path = self.data_dir / "links.jsonl"
        self.records = {}  # url -> bản ghi mới nhất
        self.seen = set()  # url đã gặp trong lần chạy này
        self.since_checkpoint = 0

    @classmethod
    def from_crawler(cls, crawler):
        return cls(crawler.settings["DATA_DIR"])

    def open_spider(self, spider=None):
        self.files_dir.mkdir(parents=True, exist_ok=True)
        for tmp in self.files_dir.glob("*.tmp"):  # tệp dở dang của lần chạy bị ngắt
            tmp.unlink()
        if self.raw_path.exists():
            with open(self.raw_path, encoding="utf-8") as f:
                for number, line in enumerate(f, 1):
                    if not line.strip():
                        continue
                    try:
                        record = json.loads(line)
                        self.records[record["url"]] = record
                    except (ValueError, KeyError):
                        logger.warning("bỏ qua dòng hỏng %s:%d", self.raw_path, number)

    def close_spider(self, spider=None):
        self._flush()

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
            tmp = path.with_name(name + ".tmp")
            tmp.write_bytes(body)
            os.replace(tmp, path)  # tên tệp là hash nội dung nên tệp cụt sẽ bị tin mãi nếu ghi trực tiếp
        item["file"] = f"data/files/{name}"
        self.records[item["url"]] = item  # upsert: thêm mới hoặc thay bản ghi cũ
        self.since_checkpoint += 1
        if self.since_checkpoint >= self.CHECKPOINT_EVERY:
            self._flush()
        return item

    def _flush(self):
        self.since_checkpoint = 0
        self._write_atomic(self.links_path, self._edge_lines())
        self._write_atomic(self.raw_path, (self._dump(r) for r in self.records.values()))

    def _edge_lines(self):
        for record in self.records.values():
            for link in record["links"]:
                yield self._dump({"source": record["url"], "target": link["url"], "anchor": link["anchor"]})

    @staticmethod
    def _dump(obj):
        return json.dumps(obj, ensure_ascii=False)

    @staticmethod
    def _write_atomic(path, lines):
        tmp = path.with_name(path.name + ".tmp")
        with open(tmp, "w", encoding="utf-8", newline="\n") as f:
            for line in lines:
                f.write(line + "\n")
        os.replace(tmp, path)
