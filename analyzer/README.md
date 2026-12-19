# Analyzer and indexer handoff

## Runtime setup

Requires JDK 21 and Maven 3.9+. VnCoreNLP is loaded from its official 1.2 fat JAR at runtime, so it is not a Maven dependency and neither its binary nor its model files belong in Git. Place `VnCoreNLP-1.2.jar` in the repository root beside the `models/` directory. Alternatively set `VNCORENLP_JAR` to the JAR path. The matching VnCoreNLP model distribution must be available as `models/` relative to the process working directory.

## Build and run

From the repository root:

```sh
mvn -DskipTests package
mvn exec:java -Dexec.args="data/pages.jsonl index"
```

The indexer accepts input JSONL and index directory as its first two arguments. Defaults are `data/pages.jsonl` and `index`. It requires a non-empty `url`; malformed JSON or missing URLs stop the run with the source line number. A URL already in the index is replaced, making reruns safe for upserts.

## Index schema for member 4

| Field | Type | Stored | Analysis / use |
|---|---|---:|---|
| `url` | StringField | yes | Exact URL; unique upsert key |
| `title` | TextField | yes | VnCoreNLP `wseg`; segmented terms have `_` between syllables |
| `body` | TextField | yes | VnCoreNLP `wseg`; segmented terms have `_` between syllables |
| `anchor` | TextField | yes | Anchor strings joined and segmented with VnCoreNLP |
| `title_raw` | TextField | yes | NFC syllable text for phrase matching |
| `body_raw` | TextField | yes | NFC syllable text for phrase matching |

All indexed text uses the public `VietnameseLuceneAnalyzer` (whitespace tokenizer plus lowercase filter). Member 4 should instantiate that same class for query parsing so underscores in VnCoreNLP terms stay intact. Segment queries for `title`, `body` and `anchor` with `VietnameseText.segment()` first; query `*_raw` with the same Lucene analyzer, keeping query words separated by spaces for phrase matching. All returned text can be read from stored fields. Open the index with Lucene `FSDirectory.open(Path.of("index"))` and `DirectoryReader.open(directory)`.

The VnCoreNLP adapter normalizes source strings to Unicode NFC, starts one pipeline per index run, and reads segmented terms from the annotation output. The adapter intentionally fails with a clear error if the JAR/API is missing instead of silently producing an index with incorrect Vietnamese tokenization.

## Input note

The supplied root `pages.jsonl` was checked as UTF-8 JSONL: all 241 records parse and the required fields are present. The indexer preserves source text and reports likely mojibake markers rather than attempting automatic repair, which could alter legitimate text.

## Smoke test / acceptance checklist

1. Use a known-good UTF-8 JSONL with two records and Vietnamese text; one record should have at least one anchor and one should have an empty anchor array.
2. Supply the official VnCoreNLP 1.2 JAR and matching `models/`, then run the build and index commands above.
3. Confirm the index command reports two indexed pages, and run it a second time. It should still contain two documents because indexing upserts by `url`.
4. In the search module, open the directory with `DirectoryReader`, confirm both URLs exist and stored fields can be retrieved, then search a segmented term such as `học_bổng` using `VietnameseLuceneAnalyzer`. Check that the matching page is returned. Search a phrase on `body_raw` with terms segmented as syllables, e.g. `học bổng`, and verify the phrase query matches only the expected page.
5. Test invalid JSON and a record without `url`; each run should fail with the offending input line number. Check stderr for the mojibake warning if the input contains suspicious UTF-8 artifacts.
