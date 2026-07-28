import unittest

from app import (
    REQUEST_SCHEMA_VERSION,
    RESPONSE_SCHEMA_VERSION,
    _parse_payload,
    _request_payload,
)


class FeedParserWorkerTest(unittest.TestCase):

    def test_parses_fixed_bytes_without_network(self) -> None:
        payload = b"""<?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0">
          <channel>
            <item>
              <title>Worker fallback item</title>
              <link>https://example.com/posts/1</link>
              <guid>worker-1</guid>
              <description><![CDATA[<p>Worker summary</p>]]></description>
              <pubDate>Wed, 15 Jul 2026 01:00:00 GMT</pubDate>
            </item>
          </channel>
        </rss>"""

        result = _parse_payload(payload, "application/rss+xml", 10)

        self.assertEqual(RESPONSE_SCHEMA_VERSION, result["schemaVersion"])
        self.assertEqual("feedparser", result["engine"])
        self.assertEqual(1, len(result["items"]))
        self.assertEqual("Worker fallback item", result["items"][0]["title"])
        self.assertEqual("worker-1", result["items"][0]["externalId"])

    def test_rejects_unknown_protocol(self) -> None:
        body = (
            '{"schemaVersion":"unknown","payloadBase64":"WA==","limit":1}'
        ).encode("utf-8")

        with self.assertRaises(Exception):
            _request_payload(body)

    def test_protocol_constants_stay_versioned(self) -> None:
        self.assertEqual("pip-hotspot-feedparser-request-v1", REQUEST_SCHEMA_VERSION)
        self.assertEqual("pip-hotspot-feedparser-response-v1", RESPONSE_SCHEMA_VERSION)


if __name__ == "__main__":
    unittest.main()
