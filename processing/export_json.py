import json


def export(pages_path, out_path):
    docs = []
    with open(pages_path, encoding="utf-8") as f:
        for line in f:
            if not line.strip():
                continue
            page = json.loads(line)
            docs.append({
                "url": page["url"],
                "title": page["title"],
                "content": page["body"],
                "desc": "\n".join(page["anchor"]),   # ghép các anchor, mỗi cái một dòng
            })
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(docs, f, ensure_ascii=False, indent=2)   # một mảng JSON, giữ chữ tiếng Việt
    return docs


if __name__ == "__main__":
    docs = export("data/pages_demo.jsonl", "data/submission.json")
    print("Đã ghi", len(docs), "tài liệu vào data/submission.json")
    print("Số tài liệu có desc:", sum(1 for d in docs if d["desc"]))