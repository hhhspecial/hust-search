import os
from pathlib import Path

BOT_NAME = "hust_crawler"
SPIDER_MODULES = ["hust_crawler.spiders"]
NEWSPIDER_MODULE = "hust_crawler.spiders"

# Đặt CRAWLER_CONTACT=email để gắn thông tin liên hệ vào User-Agent
_contact = os.environ.get("CRAWLER_CONTACT")
USER_AGENT = "HustSearchProjectBot/1.0 (university course project" + (
    f"; +mailto:{_contact}" if _contact else ""
) + ")"

ROBOTSTXT_OBEY = True
# svbk.hust.edu.vn trả 429 ở tốc độ 0.5s/4 luồng, nên giảm xuống mức lịch sự hơn
DOWNLOAD_DELAY = 1.0
CONCURRENT_REQUESTS = 8
CONCURRENT_REQUESTS_PER_DOMAIN = 2
AUTOTHROTTLE_ENABLED = True
AUTOTHROTTLE_START_DELAY = 1.0
AUTOTHROTTLE_TARGET_CONCURRENCY = 1.0
DEPTH_LIMIT = 5
DOWNLOAD_MAXSIZE = 20 * 1024 * 1024  # tệp lớn hơn 20 MB bị bỏ, Scrapy ghi log

# data/ nằm ở gốc repo, ngoài crawler/
DATA_DIR = Path(__file__).resolve().parents[2] / "data"

ITEM_PIPELINES = {"hust_crawler.pipelines.RawJsonlPipeline": 300}

LOG_LEVEL = "INFO"
FEED_EXPORT_ENCODING = "utf-8"
