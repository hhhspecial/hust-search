from contextlib import asynccontextmanager
from pathlib import Path
from threading import Lock
from typing import Annotated

import httpx
from fastapi import FastAPI, HTTPException, Query, Response
from fastapi.responses import FileResponse
from fastapi.staticfiles import StaticFiles

from eval.evaluate import as_csv, evaluate, label_path, load_labels
from web.backend import HttpSearch, QueryText, Results

STATIC = Path(__file__).with_name("static")
Text = Annotated[QueryText, Query()]


@asynccontextmanager
async def lifespan(app):
    with httpx.Client(timeout=10) as client:
        app.state.backend = HttpSearch.configured(client)
        app.state.measure_lock = Lock()
        app.state.snapshot = None
        yield


app = FastAPI(title="HUST Search", lifespan=lifespan)


def backend():
    if app.state.backend is None:
        raise HTTPException(503, "Chưa kết nối dịch vụ tìm kiếm. Cần đặt SEARCH_BASE_URL.")
    return app.state.backend


def call(operation, *args):
    try:
        return operation(*args)
    except httpx.TimeoutException as exc:
        raise HTTPException(504, "Dịch vụ tìm kiếm phản hồi quá chậm.") from exc
    except (httpx.HTTPError, ValueError) as exc:
        raise HTTPException(502, "Dịch vụ tìm kiếm gặp lỗi hoặc trả dữ liệu không hợp lệ.") from exc


@app.get("/api/search")
def search(query: Text, page: int = Query(1, ge=1), size: int = Query(10, ge=1, le=100)) -> Results:
    return call(backend().search, query, page, size)


@app.get("/api/suggest")
def suggest(prefix: Text) -> list[str]:
    return call(backend().suggest, prefix)


@app.get("/api/evaluation")
def evaluation():
    service = backend()
    # One consistent run for the table, CSV, report and slides. A new labels
    # file or a server restart (e.g. after an index update) invalidates it.
    with app.state.measure_lock:
        try:
            path = label_path()
            key = (path, path.stat().st_mtime_ns)
            snapshot = app.state.snapshot
            if snapshot and snapshot[0] == key:
                return snapshot[1]
            labels = load_labels(path)
        except OSError as exc:
            raise HTTPException(503, "Chưa đọc được tệp nhãn. Kiểm tra MAP_LABELS.") from exc
        except ValueError as exc:
            raise HTTPException(503, "Bộ nhãn MAP không hợp lệ. Xem eval/README.md.") from exc
        report = call(evaluate, service, labels)
        app.state.snapshot = (key, report)
        return report


@app.get("/api/evaluation.csv", response_class=Response)
def download():
    return Response("\ufeff" + as_csv(evaluation()), media_type="text/csv",
                    headers={"Content-Disposition": 'attachment; filename="map.csv"'})


@app.get("/report", include_in_schema=False)
def report():
    return FileResponse(STATIC / "report.html")


@app.get("/slides", include_in_schema=False)
def slides():
    return FileResponse(STATIC / "slides.html")


app.mount("/", StaticFiles(directory=STATIC, html=True))
