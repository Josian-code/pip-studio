import unittest

from app import _extract, _http_url


class TrafilaturaWorkerTest(unittest.TestCase):
    def test_extracts_article_without_network_access(self) -> None:
        result = _extract(
            "https://example.com/posts/1",
            "<html><body><article><h1>Title</h1>"
            + "<p>This is the first meaningful paragraph of the article.</p>"
            + "<p>This is the second meaningful paragraph with more detail.</p>"
            + "</article></body></html>",
        )

        self.assertIsNotNone(result)
        self.assertEqual("trafilatura", result["extractor"])
        self.assertIn("meaningful paragraph", result["textContent"])

    def test_rejects_non_http_url(self) -> None:
        self.assertEqual("", _http_url("file:///etc/passwd"))


if __name__ == "__main__":
    unittest.main()
