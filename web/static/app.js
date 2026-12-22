const $ = selector => document.querySelector(selector);
const params = new URLSearchParams(location.search);
const term = params.get("query")?.trim() || "";
const page = Math.max(1, parseInt(params.get("page"), 10) || 1);
const field = $("#query");
const options = $("#options");
const measuring = params.has("map");

function element(tag, text, className) {
  const node = document.createElement(tag);
  node.textContent = text;
  if (className) node.className = className;
  return node;
}

function link(text, href, className = "link") {
  const node = element("a", text, className);
  node.href = href;
  return node;
}

function renderSnippet(snippet) {
  // Parse entities in an inert template. Only copy text and Lucene's bold highlights.
  const template = document.createElement("template");
  template.innerHTML = snippet;
  const paragraph = document.createElement("p");
  for (const node of template.content.childNodes) {
    if (node.nodeType === Node.TEXT_NODE) {
      paragraph.append(node.textContent);
    } else if (node.nodeName === "B") {
      paragraph.append(element("b", node.textContent));
    }
  }
  return paragraph;
}

function queryUrl(query, page = 1) {
  return "/?" + new URLSearchParams({query, page});
}

async function get(path, signal) {
  const response = await fetch("/api/" + path, {signal});
  const data = await response.json();
  if (!response.ok) {
    throw new Error(typeof data.detail === "string" ? data.detail : "Vui lòng kiểm tra từ khóa và số trang.");
  }
  return data;
}

let timer, controller, active = -1;
function closeOptions() {
  clearTimeout(timer);
  controller?.abort();
  options.hidden = true;
  options.replaceChildren();
  field.setAttribute("aria-expanded", "false");
  field.removeAttribute("aria-activedescendant");
  active = -1;
}

field.addEventListener("input", () => {
  closeOptions();
  field.setCustomValidity("");
  const prefix = field.value.trim();
  if (!prefix) return;
  timer = setTimeout(async () => {
    controller = new AbortController();
    const {signal} = controller;
    try {
      const list = await get("suggest?" + new URLSearchParams({prefix}), signal);
      if (signal.aborted || !list.length) return;
      list.slice(0, 6).forEach((item, i) => {
        const choice = element("div", item);
        choice.id = "choice-" + i;
        choice.setAttribute("role", "option");
        choice.onmousedown = event => event.preventDefault();
        choice.onclick = () => location.assign(queryUrl(item));
        options.append(choice);
      });
      options.hidden = false;
      field.setAttribute("aria-expanded", "true");
    } catch {
      // Suggestions are optional. Keep manual search available.
    }
  }, 180);
});

field.addEventListener("blur", closeOptions);
field.addEventListener("keydown", event => {
  if (options.hidden || event.isComposing) return;
  if (event.key === "Escape") return closeOptions();
  if (event.key === "Enter" && active >= 0) {
    event.preventDefault();
    options.children[active].click();
  }
  if (!["ArrowUp", "ArrowDown"].includes(event.key)) return;
  event.preventDefault();
  const n = options.childElementCount;
  active = event.key === "ArrowDown" ? (active + 1) % n : (active <= 0 ? n - 1 : active - 1);
  Array.from(options.children).forEach((node, i) => node.setAttribute("aria-selected", i === active));
  field.setAttribute("aria-activedescendant", options.children[active].id);
});
$("form").onsubmit = event => {
  field.value = field.value.trim();
  if (!field.value) {
    event.preventDefault();
    field.setCustomValidity("Vui lòng nhập từ khóa.");
    field.reportValidity();
  }
};

async function showResults() {
  const area = $("#results");
  const size = 10;
  area.hidden = false;
  area.textContent = "Đang tìm kiếm…";
  const data = await get("search?" + new URLSearchParams({query: term, page, size}));
  area.replaceChildren();
  if (data.didYouMean) {
    const correction = element("p", "Có phải bạn muốn tìm ");
    correction.append(link(data.didYouMean, queryUrl(data.didYouMean)), "?");
    area.append(correction);
  }
  if (!data.results.length) {
    const message = data.total ? "Trang này không có kết quả." : "Không tìm thấy kết quả cho “" + term + "”.";
    area.append(element("h2", message));
    if (data.total) area.append(link("Về trang đầu", queryUrl(term)));
    return;
  }
  area.append(element("p", data.total + " kết quả cho “" + term + "”"));
  for (const hit of data.results) {
    const article = document.createElement("article");
    const title = link(hit.title || hit.url, hit.url);
    title.rel = "noopener noreferrer";
    title.target = "_blank";
    article.append(element("small", hit.url), title, renderSnippet(hit.snippet));
    area.append(article);
  }
  const pages = Math.ceil(data.total / size);
  if (pages <= 1) return;
  const bar = element("div", "", "pagination");
  if (page > 1) bar.append(link("← Trước", queryUrl(term, page - 1)));
  bar.append(element("span", "Trang " + page + " / " + pages));
  if (page < pages) bar.append(link("Tiếp →", queryUrl(term, page + 1)));
  area.append(bar);
}

async function start() {
  document.body.classList.toggle("inner", Boolean(term || measuring));
  $(measuring ? "#map" : "#home").setAttribute("aria-current", "page");
  $("#lookup").hidden = measuring;
  $("#evaluation").hidden = !measuring;
  field.value = term;
  try {
    if (term && !measuring) await showResults();
  } catch (error) {
    const area = $("#results");
    area.hidden = false;
    area.replaceChildren(element("p", error.message), link("Thử lại", location.href));
  }
}
start();
