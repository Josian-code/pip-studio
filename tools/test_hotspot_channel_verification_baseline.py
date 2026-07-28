#!/usr/bin/env python3
"""Tests for the reproducible hotspot channel verification baseline."""

from __future__ import annotations

import importlib.util
import json
import sys
import tempfile
import unittest
from pathlib import Path


MODULE_PATH = Path(__file__).with_name("hotspot-channel-verification-baseline.py")
SPEC = importlib.util.spec_from_file_location(
    "hotspot_channel_verification_baseline",
    MODULE_PATH,
)
if SPEC is None or SPEC.loader is None:
    raise RuntimeError(f"cannot load {MODULE_PATH}")
BASELINE = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = BASELINE
SPEC.loader.exec_module(BASELINE)


class HotspotChannelVerificationBaselineTest(unittest.TestCase):

    def test_named_placeholder_compiles(self) -> None:
        result = BASELINE.template_compile(
            "参数模板",
            "/naver/search/:category/:keyword",
            "category|keyword",
        )

        self.assertTrue(result["compiled"])
        self.assertEqual(["category", "keyword"], result["placeholders"])
        self.assertEqual([], result["errors"])

    def test_interpolated_rsshub_placeholder_compiles(self) -> None:
        result = BASELINE.template_compile(
            "参数模板",
            "/kurogames/wutheringwaves/news/:${Parameter.Language}?",
            "[Parameter.Language]",
        )

        self.assertTrue(result["compiled"])
        self.assertEqual(["Language"], result["placeholders"])
        self.assertEqual(["Language"], result["declaredParameters"])
        self.assertEqual([], result["requiredParameters"])
        self.assertEqual(["Language"], result["optionalParameters"])

    def test_template_compile_distinguishes_required_and_optional_parameters(self) -> None:
        result = BASELINE.template_compile(
            "参数模板",
            "/example/:category/:tag?/:${parameter.language}?",
            "category|tag|language",
        )

        self.assertTrue(result["compiled"])
        self.assertEqual(["category"], result["requiredParameters"])
        self.assertEqual(["language", "tag"], result["optionalParameters"])

    def test_url_host_and_extension_placeholders_compile(self) -> None:
        host_result = BASELINE.template_compile(
            "参数模板",
            "https://:site.wordpress.com/feed",
            "site",
        )
        extension_result = BASELINE.template_compile(
            "参数模板",
            "https://github.com/:owner/:repo/commits/:branch.atom",
            "owner|repo|branch",
        )

        self.assertTrue(host_result["compiled"])
        self.assertEqual(["site"], host_result["placeholders"])
        self.assertTrue(extension_result["compiled"])
        self.assertEqual(
            ["branch", "owner", "repo"],
            extension_result["placeholders"],
        )

    def test_wildcard_route_with_declared_parameters_is_not_a_defect(self) -> None:
        result = BASELINE.template_compile(
            "参数模板",
            "/microsoft/mcr/product/*",
            "product",
        )

        self.assertTrue(result["compiled"])
        self.assertEqual(1, result["wildcardCount"])
        self.assertIn("parameters_bound_by_wildcard", result["warnings"])

    def test_literal_example_with_parameter_documentation_is_not_a_defect(self) -> None:
        result = BASELINE.template_compile(
            "参数模板",
            "/jiemian/pro/lists/12",
            "id",
        )

        self.assertTrue(result["compiled"])
        self.assertIn(
            "declared_parameters_document_runtime_choices",
            result["warnings"],
        )

    def test_undeclared_named_placeholder_is_a_defect(self) -> None:
        result = BASELINE.template_compile(
            "参数模板",
            "/example/:category/:keyword",
            "category",
        )

        self.assertFalse(result["compiled"])
        self.assertEqual(["keyword"], result["missingDeclarations"])
        self.assertIn("placeholder_declaration_missing", result["errors"])

    def test_fixed_rsshub_route_requires_provider_instance(self) -> None:
        status, reason, labels, compilation = BASELINE.static_status(
            "rss",
            "固定频道",
            "rss",
            "/openai/news",
            "",
        )

        self.assertEqual("REQUIRES_CONFIGURATION", status)
        self.assertEqual("feed_provider_instance_required", reason)
        self.assertEqual(["provider_instance_required"], labels)
        self.assertIsNone(compilation)

    def test_direct_feed_remains_pending_until_live_probe(self) -> None:
        status, reason, labels, compilation = BASELINE.static_status(
            "rss",
            "固定频道",
            "rss",
            "https://example.com/feed.xml",
            "",
        )

        self.assertEqual("NOT_TESTED", status)
        self.assertEqual("live_probe_required", reason)
        self.assertEqual([], labels)
        self.assertIsNone(compilation)

    def test_hotlist_url_alone_does_not_prove_parser_configuration(self) -> None:
        status, reason, labels, compilation = BASELINE.static_status(
            "hotlist",
            "ranking_feed",
            "json",
            "https://example.com/api/hot",
            "",
        )

        self.assertEqual("REQUIRES_CONFIGURATION", status)
        self.assertEqual("json_runtime_configuration_required", reason)
        self.assertEqual(["runtime_configuration_required"], labels)
        self.assertIsNone(compilation)

    def test_active_configuration_gap_blocks_release(self) -> None:
        records = [
            {
                "inventoryKey": "HOTLIST:example:hot",
                "channelKind": "hotlist",
                "platformKey": "example",
                "expectedMode": "json",
                "sourceUrl": "https://example.com/api/hot",
                "directoryType": "ranking_feed",
                "validationEnvironment": "catalog-static-v1",
                "diagnosticLabels": ["runtime_configuration_required"],
                "status": "REQUIRES_CONFIGURATION",
                "lifecycle": "active",
                "sourceStatus": "已覆盖",
            }
        ]

        summary = BASELINE.build_summary(
            BASELINE.ROOT / "tmp/workbook.xlsx",
            "workbook-hash",
            "2026-07-15T00:00:00Z",
            records,
        )

        self.assertEqual(
            1,
            summary["releaseGate"]["activeConfigurationGapCount"],
        )
        self.assertFalse(summary["releaseGate"]["releaseReady"])
        self.assertIn(
            "active渠道仍缺少可执行采集配置或Provider实例",
            summary["releaseGate"]["blockingReasons"],
        )

    def test_release_acceptance_manifest_closes_short_window_gates(self) -> None:
        manifest = {
            "schemaVersion": "hotspot-release-acceptance-v1",
            "workbookSha256": "expected-hash",
            "acceptedAt": "2026-07-15T00:00:00Z",
            "testWindow": {
                "passed": True,
                "totalDurationSeconds": 120,
                "maximumDurationSeconds": 1800,
            },
            "capacity": {
                "passed": True,
                "minimumActiveChannelCount": 5000,
                "headroomActiveChannelCount": 8000,
                "firstActivationChannelCount": 5000,
            },
            "feedParser": {
                "passed": True,
                "realFeedValidated": True,
                "promotionValidated": True,
                "rollbackValidated": True,
            },
            "multiInstance": {
                "passed": True,
                "normalInstanceCount": 3,
                "failureRecoveryValidated": True,
                "fencingValidated": True,
                "idempotencyValidated": True,
            },
            "webSub": {
                "localProtocolTestsPassed": True,
                "pollingFallbackValidated": True,
                "enabledByDefault": False,
                "deploymentValidated": False,
            },
        }
        with tempfile.TemporaryDirectory() as directory:
            acceptance_path = Path(directory) / "release-acceptance.json"
            acceptance_path.write_text(
                json.dumps(manifest),
                encoding="utf-8",
            )

            acceptance = BASELINE.load_release_acceptance(
                acceptance_path,
                "expected-hash",
            )

        self.assertTrue(acceptance["testWindowWithinLimit"])
        self.assertTrue(acceptance["capacityAcceptancePassed"])
        self.assertTrue(acceptance["feedParserAcceptancePassed"])
        self.assertTrue(acceptance["multiInstanceAcceptancePassed"])
        self.assertTrue(acceptance["webSubProtocolAcceptancePassed"])
        self.assertTrue(acceptance["webSubReleaseCompatible"])
        self.assertFalse(acceptance["webSubDeploymentValidated"])

    def test_release_acceptance_rejects_long_or_stale_evidence(self) -> None:
        stale_manifest = {
            "schemaVersion": "hotspot-release-acceptance-v1",
            "workbookSha256": "stale-hash",
        }
        with tempfile.TemporaryDirectory() as directory:
            acceptance_path = Path(directory) / "release-acceptance.json"
            acceptance_path.write_text(
                json.dumps(stale_manifest),
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ValueError, "workbook hash mismatch"):
                BASELINE.load_release_acceptance(
                    acceptance_path,
                    "expected-hash",
                )

            stale_manifest["workbookSha256"] = "expected-hash"
            stale_manifest["testWindow"] = {
                "passed": True,
                "totalDurationSeconds": 1801,
                "maximumDurationSeconds": 1800,
            }
            acceptance_path.write_text(
                json.dumps(stale_manifest),
                encoding="utf-8",
            )
            acceptance = BASELINE.load_release_acceptance(
                acceptance_path,
                "expected-hash",
            )

        self.assertFalse(acceptance["testWindowWithinLimit"])
        self.assertFalse(acceptance["capacityAcceptancePassed"])

    def test_generated_csv_is_stable_across_write_and_check(self) -> None:
        files = {
            "collector-defects.csv": BASELINE.csv_text(
                [
                    {
                        "inventoryKey": "RSS:example:feed",
                        "status": "COLLECTOR_DEFECT",
                    }
                ],
                {"COLLECTOR_DEFECT"},
            )
        }
        self.assertNotIn("\r\n", files["collector-defects.csv"])

        with tempfile.TemporaryDirectory() as directory:
            output_dir = Path(directory)
            BASELINE.check_or_write(output_dir, files, False)
            BASELINE.check_or_write(output_dir, files, True)

    def test_live_probe_results_merge_by_workbook_hash_and_inventory_key(self) -> None:
        records = [
            {
                "inventoryKey": "RSS:example:feed",
                "validationEnvironment": "catalog-static-v1",
                "status": "NOT_TESTED",
                "reasonCode": "live_probe_required",
                "actualMode": "",
                "diagnosticLabels": [],
            }
        ]
        with tempfile.TemporaryDirectory() as directory:
            results_path = Path(directory) / "live-probe-results.jsonl"
            results_path.write_text(
                json.dumps(
                    {
                        "schemaVersion": "hotspot-live-probe-result-v1",
                        "workbookHash": "expected-hash",
                        "inventoryKey": "RSS:example:feed",
                        "actualMode": "rss",
                        "channelId": 101,
                        "platformKey": "example",
                        "channelKey": "feed",
                        "collectConfigHash": "config-hash",
                        "adapterCode": "generic_rss",
                        "fieldCoverageJson": "{\"title\":true}",
                        "adapterVersion": "java-adapter-v2",
                        "configVersion": "hotspot-source-profile-v2",
                        "status": "PASS",
                        "reasonCode": "items_parsed",
                        "statusCode": 200,
                        "itemCount": 5,
                        "latencyMillis": 42,
                        "validationEnvironment": "production-fetch-runtime-v1",
                        "completedAt": "2026-07-15T00:00:00Z",
                    },
                    ensure_ascii=False,
                )
                + "\n",
                encoding="utf-8",
            )

            merged = BASELINE.merge_live_results(
                records,
                "expected-hash",
                results_path,
            )

        self.assertEqual("PASS", merged[0]["status"])
        self.assertEqual("rss", merged[0]["actualMode"])
        self.assertEqual(5, merged[0]["runtimeEvidence"]["itemCount"])
        self.assertEqual(101, merged[0]["runtimeEvidence"]["channelId"])
        self.assertEqual(
            "config-hash",
            merged[0]["runtimeEvidence"]["collectConfigHash"],
        )
        self.assertIn("live_probe_evidence", merged[0]["diagnosticLabels"])

    def test_live_probe_hash_mismatch_is_rejected(self) -> None:
        records = [
            {
                "inventoryKey": "RSS:example:feed",
                "diagnosticLabels": [],
            }
        ]
        with tempfile.TemporaryDirectory() as directory:
            results_path = Path(directory) / "live-probe-results.jsonl"
            results_path.write_text(
                json.dumps(
                    {
                        "workbookHash": "stale-hash",
                        "inventoryKey": "RSS:example:feed",
                        "status": "PASS",
                    }
                )
                + "\n",
                encoding="utf-8",
            )

            with self.assertRaisesRegex(ValueError, "workbook hash mismatch"):
                BASELINE.merge_live_results(
                    records,
                    "expected-hash",
                    results_path,
                )


if __name__ == "__main__":
    unittest.main()
