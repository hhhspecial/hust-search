package edu.hust.search.search;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * Dịch vụ tìm kiếm cho web (người 5) và dòng lệnh để thử.
 *
 * <pre>
 * java -jar search/target/hust-search.jar [serve] [--index=index] [--port=9100]
 * java -jar search/target/hust-search.jar query "học bổng" [--page=1] [--size=10]
 * java -jar search/target/hust-search.jar explain "học bổng" https://ctsv.hust.edu.vn/a
 *
 * Tùy chọn chung:
 *   --index=index                  thư mục chỉ mục Lucene
 *   --synonyms-file=data/synonyms.txt
 *   --synonyms=on|off              mặc định khi request không ghi rõ (mặc định off)
 *   --prf=on|off                   mặc định khi request không ghi rõ (mặc định off)
 *   --prf-docs=5 --prf-terms=5 --prf-weight=0.3
 *   --fold=on|off                  tìm kiếm không dấu (mặc định on)
 *   --segmenter=vncorenlp|simple   simple chỉ dùng thử khi chưa có VnCoreNLP
 *   --vncorenlp=đường/dẫn/VnCoreNLP-1.2.jar  (mặc định lấy biến VNCORENLP_JAR)
 *   --host=127.0.0.1 --port=9100
 * </pre>
 *
 * HTTP: GET /search?query=&page=1&size=10[&synonyms=0|1][&prf=0|1][&fold=0|1], GET /suggest?prefix=,
 * GET /explain?query=&url=[&synonyms=][&prf=], GET /health.
 */
public final class SearchServer {
    private static final ObjectMapper JSON = new ObjectMapper();

    private SearchServer() {}

    public static void main(String[] argv) throws Exception {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));
        Args args = Args.parse(argv);
        String command = args.positional.isEmpty() ? "serve" : args.positional.get(0);

        try (Segmenter segmenter = segmenter(args);
             SearchEngine engine = SearchEngine.open(Path.of(args.get("index", "index")), segmenter,
                     synonyms(args, segmenter), defaults(args))) {
            switch (command) {
                case "serve" -> serve(engine, args);
                case "query" -> {
                    String q = args.arg(1, "query");
                    SearchOptions o = options(engine.defaults(), args.named);
                    System.err.print(engine.describe(q, o));
                    SearchResponse r = engine.search(q, args.integer("page", 1), args.integer("size", 10), o);
                    System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(r));
                }
                case "suggest" -> System.out.println(JSON.writeValueAsString(engine.suggest(args.arg(1, "prefix"))));
                case "explain" -> System.out.println(engine.explain(args.arg(1, "query"), args.arg(2, "url"),
                        options(engine.defaults(), args.named)));
                default -> throw new IllegalArgumentException("Lệnh không hợp lệ: " + command
                        + " (dùng serve, query, suggest, explain)");
            }
        }
    }

    // ------------------------------------------------------------------ setup

    private static Segmenter segmenter(Args args) throws IOException {
        String kind = args.get("segmenter", "vncorenlp");
        if (kind.equals("simple")) {
            System.err.println("Cảnh báo: dùng bộ tách từ đơn giản, kết quả sẽ không khớp chỉ mục tách bằng VnCoreNLP.");
            return Segmenter.simple();
        }
        String jar = args.get("vncorenlp", System.getenv().getOrDefault("VNCORENLP_JAR", "VnCoreNLP-1.2.jar"));
        return Segmenter.vnCoreNlp(Path.of(jar));
    }

    private static SynonymDictionary synonyms(Args args, Segmenter segmenter) throws IOException {
        Path file = Path.of(args.get("synonyms-file", "data/synonyms.txt"));
        if (!Files.isRegularFile(file)) {
            System.err.println("Không thấy " + file + ", tắt tính năng đồng nghĩa.");
            return SynonymDictionary.empty();
        }
        return SynonymDictionary.load(file, segmenter);
    }

    private static SearchOptions defaults(Args args) {
        return new SearchOptions(
                bool(args.get("synonyms", "off")), bool(args.get("prf", "off")),
                args.integer("prf-docs", 5), args.integer("prf-terms", 5),
                Float.parseFloat(args.get("prf-weight", "0.3")), bool(args.get("fold", "on")));
    }

    static SearchOptions options(SearchOptions defaults, Map<String, String> params) {
        SearchOptions o = defaults;
        if (params.containsKey("synonyms")) o = o.withSynonyms(bool(params.get("synonyms")));
        if (params.containsKey("prf")) o = o.withPrf(bool(params.get("prf")));
        if (params.containsKey("fold")) o = o.withFold(bool(params.get("fold")));
        return o;
    }

    static boolean bool(String value) {
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "1", "true", "on", "yes" -> true;
            case "0", "false", "off", "no" -> false;
            default -> throw new IllegalArgumentException("Giá trị bật/tắt không hợp lệ: " + value);
        };
    }

    // ------------------------------------------------------------------ HTTP

    private static void serve(SearchEngine engine, Args args) throws IOException {
        String host = args.get("host", "127.0.0.1");
        int port = args.integer("port", 9100);
        HttpServer server = HttpServer.create(new InetSocketAddress(host, port), 0);
        server.setExecutor(Executors.newFixedThreadPool(8));

        server.createContext("/search", ex -> handle(ex, p -> {
            String query = requireQuery(p.get("query"));
            int page = intParam(p, "page", 1);
            int size = intParam(p, "size", 10);
            return engine.search(query, page, size, options(engine.defaults(), p));
        }));
        server.createContext("/suggest", ex -> handle(ex, p -> {
            String prefix = TextUtil.nfc(p.getOrDefault("prefix", ""));
            return prefix.isEmpty() || prefix.length() > 256 ? List.of() : engine.suggest(prefix);
        }));
        server.createContext("/explain", ex -> handleText(ex, p ->
                engine.explain(requireQuery(p.get("query")), require(p, "url"), options(engine.defaults(), p))));
        server.createContext("/health", ex -> handle(ex, p -> Map.of(
                "status", "ok", "docs", engine.numDocs(), "synonymGroups", engine.synonymGroups(),
                "defaults", engine.defaults())));
        server.start();
        System.out.printf("Dịch vụ tìm kiếm chạy tại http://%s:%d (%d tài liệu, %d nhóm đồng nghĩa, mặc định: %s)%n",
                host, port, engine.numDocs(), engine.synonymGroups(), engine.defaults().label());
        try {
            Thread.currentThread().join();
        } catch (InterruptedException e) {
            server.stop(0);
        }
    }

    private interface Handler { Object apply(Map<String, String> params) throws Exception; }

    private static void handle(HttpExchange ex, Handler handler) throws IOException {
        try (ex) {
            if (!ex.getRequestMethod().equals("GET")) {
                send(ex, 405, error("Chỉ hỗ trợ GET"));
                return;
            }
            Object body;
            try {
                body = handler.apply(query(ex));
            } catch (IllegalArgumentException e) {
                send(ex, 400, error(e.getMessage()));
                return;
            } catch (Exception e) {
                e.printStackTrace();
                send(ex, 500, error("Lỗi máy chủ: " + e));
                return;
            }
            send(ex, 200, JSON.writeValueAsBytes(body));
        }
    }

    private static void handleText(HttpExchange ex, Handler handler) throws IOException {
        try (ex) {
            int status = 200;
            String text;
            try {
                text = String.valueOf(handler.apply(query(ex)));
            } catch (IllegalArgumentException e) {
                status = 400;
                text = e.getMessage();
            } catch (Exception e) {
                status = 500;
                text = "Lỗi máy chủ: " + e;
            }
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            ex.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = ex.getResponseBody()) { out.write(bytes); }
        }
    }

    private static void send(HttpExchange ex, int status, byte[] json) throws IOException {
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(status, json.length);
        try (OutputStream out = ex.getResponseBody()) { out.write(json); }
    }

    private static byte[] error(String message) throws IOException {
        return JSON.writeValueAsBytes(Map.of("error", message == null ? "" : message));
    }

    static Map<String, String> query(HttpExchange ex) {
        return parseQuery(ex.getRequestURI().getRawQuery());
    }

    static Map<String, String> parseQuery(String raw) {
        Map<String, String> out = new HashMap<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            String key = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), StandardCharsets.UTF_8);
            String value = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            out.putIfAbsent(key, value);
        }
        return out;
    }

    private static String requireQuery(String value) {
        String q = TextUtil.nfc(value);
        if (q.isEmpty() || q.length() > 256) throw new IllegalArgumentException("query phải dài 1–256 ký tự");
        return q;
    }

    private static String require(Map<String, String> p, String key) {
        String v = p.get(key);
        if (v == null || v.isBlank()) throw new IllegalArgumentException("Thiếu tham số " + key);
        return v.strip();
    }

    private static int intParam(Map<String, String> p, String key, int def) {
        String v = p.get(key);
        if (v == null || v.isBlank()) return def;
        try {
            return Integer.parseInt(v.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " phải là số nguyên");
        }
    }

    // ------------------------------------------------------------------ CLI args

    private record Args(List<String> positional, Map<String, String> named) {
        static Args parse(String[] argv) {
            List<String> pos = new ArrayList<>();
            Map<String, String> named = new HashMap<>();
            for (String a : argv) {
                if (a.startsWith("--")) {
                    int eq = a.indexOf('=');
                    if (eq < 0) named.put(a.substring(2), "on");
                    else named.put(a.substring(2, eq), a.substring(eq + 1));
                } else {
                    pos.add(a);
                }
            }
            return new Args(pos, named);
        }

        String get(String key, String def) { return named.getOrDefault(key, def); }

        int integer(String key, int def) { return named.containsKey(key) ? Integer.parseInt(named.get(key)) : def; }

        /**
         * Tham số thứ index. Giá trị "-" nghĩa là đọc một dòng UTF-8 từ stdin: trên Windows, Java nhận
         * tham số dòng lệnh theo bảng mã cũ nên chữ có dấu bị hỏng (h?c), còn stdin thì không.
         */
        String arg(int index, String name) throws IOException {
            if (positional.size() <= index) throw new IllegalArgumentException("Thiếu tham số <" + name + ">");
            String value = positional.get(index);
            if (!value.equals("-")) return value;
            var in = new java.io.BufferedReader(new java.io.InputStreamReader(System.in, StandardCharsets.UTF_8));
            String line = in.readLine();
            return line == null ? "" : line.replace("\uFEFF", "").strip();
        }
    }
}
