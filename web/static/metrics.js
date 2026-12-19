// Use the same completed run for the evaluation page, report and slides.
async function showMetrics(area) {
  area.textContent = "Đang tính MAP…";
  try {
    const response = await fetch("/api/evaluation");
    const report = await response.json();
    if (!response.ok) throw new Error(report.detail);
    const format = value => value.toFixed(6).replace(".", ",");
    const summary = document.createElement("div");
    summary.className = "summary";
    const value = document.createElement("strong");
    value.textContent = "MAP " + format(report.map);
    const link = document.createElement("a");
    link.href = "/api/evaluation.csv";
    link.className = "action";
    link.textContent = "Tải bảng CSV ↓";
    summary.append(value, link);

    const date = new Date(report.measured_at).toLocaleString("vi-VN");
    const info = document.createElement("small");
    info.textContent = report.rows.length + " truy vấn · Đo lúc " + date;
    area.replaceChildren(summary, info);

    if (area.hasAttribute("data-compact")) {
      const lowest = report.rows.reduce((a, b) => a.ap <= b.ap ? a : b);
      const detail = document.createElement("p");
      const query = lowest.query.length > 60 ? lowest.query.slice(0, 57) + "…" : lowest.query;
      detail.textContent = "AP thấp nhất là " + format(lowest.ap) + " ở truy vấn “" + query + "”.";
      area.append(detail);
      return;
    }

    const wrapper = document.createElement("div");
    wrapper.className = "table";
    const table = document.createElement("table");
    const head = table.createTHead().insertRow();
    for (const label of ["Truy vấn", "URL liên quan", "Kết quả", "Hạng liên quan", "AP"]) {
      const th = document.createElement("th");
      th.textContent = label;
      head.append(th);
    }
    const body = table.createTBody();
    for (const item of report.rows) {
      const row = body.insertRow();
      const query = document.createElement("a");
      query.className = "link";
      query.textContent = item.query;
      query.href = "/?" + new URLSearchParams({query: item.query});
      row.insertCell().append(query);
      for (const text of [item.relevant, item.returned, item.ranks.join(", ") || "–", format(item.ap)]) {
        row.insertCell().textContent = text;
      }
    }
    wrapper.append(table);
    area.append(wrapper);
  } catch (error) {
    area.textContent = "Chưa có kết quả đo. " + error.message;
  }
}

const measure = document.querySelector("#measure");
if (measure && (!document.querySelector("#lookup") || new URLSearchParams(location.search).has("map"))) {
  showMetrics(measure);
}
