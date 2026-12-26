# Analyzer and indexer handoff

## Runtime setup

Requires JDK 21+ and Maven 3.9+. VnCoreNLP is loaded from its official 1.2 fat JAR at runtime, so it is not a Maven dependency and neither its binary nor its model files belong in Git. Place `VnCoreNLP-1.2.jar` in the repository root beside the `models/` directory. Alternatively set `VNCORENLP_JAR` to the JAR path. The word segmentation model must be in `models/wordsegmenter/` beside the JAR: VnCoreNLP finds it from the JAR location, not from the process working directory.

## Build and run

From the repository root:

```sh
mvn test
mvn compile exec:java "-Dexec.args=data/pages.jsonl index"
# or, from the exported submission file (adjust the path if it is elsewhere):
mvn compile exec:java "-Dexec.args=data/submission.json index"
```

Keep the quotes around the whole `-Dexec.args=...` argument; PowerShell needs them.

The indexer accepts an input file and index directory as its first two arguments. The input is either `pages.jsonl` (`url`, `title`, `body`, `anchor` array, one record per line) or `submission.json` (a JSON array of `url`, `title`, `content`, `desc`); the format is detected from the content. `content` is indexed as `body`, and each line of `desc` as one anchor, so both inputs give the same index schema. Defaults are `data/pages.jsonl` and `index`. It requires a non-empty `url` and a `body`/`content` string; malformed or incomplete records stop the run with the line number (JSONL) or record number (array), and nothing from a failed run is committed. A URL already in the index is replaced, making reruns safe for upserts. URLs that have disappeared from the input are not removed; delete the index directory first for a clean rebuild.

## Index schema for member 4

| Field | Type | Stored | Analysis / use |
|---|---|---:|---|
| `url` | StringField | yes | Exact URL; unique upsert key |
| `title` | TextField | yes | VnCoreNLP `wseg`; segmented terms have `_` between syllables |
| `body` | TextField | yes | VnCoreNLP `wseg`; segmented terms have `_` between syllables |
| `anchor` | TextField | yes | Anchor strings joined and segmented with VnCoreNLP |
| `title_raw` | TextField | yes | NFC syllable text for phrase matching |
| `body_raw` | TextField | yes | NFC syllable text for phrase matching |

`title`, `body` and `anchor` use `VietnameseLuceneAnalyzer`, which keeps VnCoreNLP underscore-joined words intact. `title_raw` and `body_raw` use Lucene `StandardAnalyzer` via `HustIndexAnalyzer`; it separates punctuation from adjacent words and keeps syllables available for phrase queries. Member 4 must use `HustIndexAnalyzer.create()` for query parsing so each field gets the matching analyzer. Segment query text for `title`, `body` and `anchor` with `VietnameseText.segment()` first. For `*_raw`, send the original syllable query (for example, `"bổng, sinh"`) through the shared analyzer. All returned text can be read from stored fields. Open the index with Lucene `FSDirectory.open(Path.of("index"))` and `DirectoryReader.open(directory)`.

The VnCoreNLP adapter normalizes source strings to Unicode NFC, starts one pipeline per index run, and reads segmented terms from the annotation output. The adapter intentionally fails with a clear error if the JAR/API is missing instead of silently producing an index with incorrect Vietnamese tokenization.

## Input note

The current `submission.json` was checked as UTF-8: all 241 records parse, `url`, `title` and `content` are never empty, and 23 records have an empty `desc` (no anchor). The indexer preserves source text and reports likely mojibake markers rather than attempting automatic repair, which could alter legitimate text.

## Smoke test / acceptance checklist

1. Use a known-good UTF-8 input with two records and Vietnamese text; one record should have at least one anchor and one should have an empty anchor array.
2. Supply the official VnCoreNLP 1.2 JAR with `models/` beside it, then run the build and index commands above.
3. Confirm the index command reports two indexed pages, and run it a second time. It should still contain two documents because indexing upserts by `url`.
4. In the search module, open the directory with `DirectoryReader`, confirm both URLs exist and stored fields can be retrieved, then search a segmented term such as `học_bổng` using `HustIndexAnalyzer.create()`. Check that the matching page is returned. Search a phrase on `body_raw` containing punctuation, e.g. `"bổng, sinh"`, and verify punctuation does not prevent the expected phrase match.
5. Test invalid JSON, a record without `url` and one without `body`/`content`; each run should fail with the offending line or record number. Check stderr for the mojibake warning if the input contains suspicious UTF-8 artifacts.

## Automated tests

Run `mvn test`. `HustIndexAnalyzerTest` checks punctuation removal and underscore preservation. `IndexerIntegrationTest` loads the real VnCoreNLP runtime, indexes a temporary two-page fixture, reruns the build to check URL upserts, verifies a raw phrase with punctuation, checks that both input formats produce the same stored fields, and checks that bad records report their position and commit nothing. The integration tests are skipped if the VnCoreNLP JAR is unavailable.

Verified on 2026-12-25 with VnCoreNLP 1.2 and its `wseg` model on JDK 26: `mvn test` passed all 6 tests (0 failures, 0 errors, 0 skipped). The separate full-data smoke run indexed all 241 records in `submission.json`, with stored fields identical to the earlier index built from `pages.jsonl`.
