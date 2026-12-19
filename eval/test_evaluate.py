import json
import unittest
from unittest.mock import Mock, patch

from eval.evaluate import Judgment, as_csv, evaluate, load_labels, main, ranking, score
from web.backend import Hit, Results


class EvaluationTests(unittest.TestCase):
    def test_duplicates_and_missing_results(self):
        row = score(["a", "a", "b"], ["a", "b", "c", "c"])
        self.assertEqual(row["ranks"], [1, 3])
        self.assertAlmostEqual(row["ap"], (1 + 2 / 3) / 3)

    def test_empty_results(self):
        self.assertEqual(score([], ["a"])["ap"], 0)
        self.assertEqual(score(["b"], ["a"])["ap"], 0)
        with self.assertRaises(ValueError):
            score([], [])

    def test_invalid_labels(self):
        path = Mock()
        item = dict(query="q", relevant=["https://document.test"])
        for invalid in ([], [item, item], [dict(item, relevant=[])],
                        [dict(item, relevant=["x"])], [dict(item, query=" ")]):
            path.read_text.return_value = json.dumps(invalid)
            with self.assertRaises(ValueError):
                load_labels(path)

    def test_mean_includes_queries_with_no_hits(self):
        url = "https://document.test"
        labels = [Judgment(query=q, relevant={url}) for q in ("a", "b")]
        with patch("eval.evaluate.ranking", side_effect=[[url], []]):
            self.assertEqual(evaluate(Mock(), labels)["map"], 0.5)

    def test_pagination(self):
        backend = Mock()
        hits = [Hit(url=f"https://document.test/{i}", title="", snippet="", score=0)
                for i in range(3)]
        backend.search.side_effect = [Results(total=3, results=hits[:2]),
                                      Results(total=3, results=hits[2:])]
        self.assertEqual(list(ranking(backend, "q", 2)), [h.url for h in hits])
        backend.search.assert_called_with("q", 2, 2)

    def test_partial_page_or_changed_total(self):
        backend = Mock()
        hit = Hit(url="https://document.test", title="", snippet="", score=0)
        for final in (Results(total=2, results=[]), Results(total=3, results=[hit])):
            backend.search.side_effect = [Results(total=2, results=[hit]), final]
            with self.assertRaises(ValueError):
                list(ranking(backend, "q", 1))

    def test_csv_formula(self):
        row = dict(query="=SUM(1,2)", **score([], ["a"]))
        self.assertIn("\"'=SUM(1,2)\"", as_csv(dict(rows=[row], map=0)))

    def test_cli_requires_config(self):
        with patch.dict("os.environ", SEARCH_BASE_URL=""), patch("sys.argv", ["evaluate"]), \
                patch("sys.stderr"), self.assertRaises(SystemExit) as error:
            main()
        self.assertEqual(error.exception.code, 2)
