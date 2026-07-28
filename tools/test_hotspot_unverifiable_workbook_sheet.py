#!/usr/bin/env python3
"""Tests for the unverifiable-channel workbook sheet generator."""

from __future__ import annotations

import importlib.util
import sys
import tempfile
import unittest
from pathlib import Path

from openpyxl import Workbook


MODULE_PATH = Path(__file__).with_name("hotspot-unverifiable-workbook-sheet.py")
SPEC = importlib.util.spec_from_file_location(
    "hotspot_unverifiable_workbook_sheet",
    MODULE_PATH,
)
if SPEC is None or SPEC.loader is None:
    raise RuntimeError(f"cannot load {MODULE_PATH}")
WORKBOOK_SHEET = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = WORKBOOK_SHEET
SPEC.loader.exec_module(WORKBOOK_SHEET)


class HotspotUnverifiableWorkbookSheetTest(unittest.TestCase):

    def test_existing_rows_normalizes_blank_cells(self) -> None:
        with tempfile.TemporaryDirectory() as temporary_directory:
            workbook_path = Path(temporary_directory) / "inventory.xlsx"
            workbook = Workbook()
            sheet = workbook.active
            sheet.title = WORKBOOK_SHEET.SHEET_NAME
            sheet.append(["平台区域"])
            workbook.save(workbook_path)
            workbook.close()

            rows = WORKBOOK_SHEET.existing_rows(workbook_path)

        self.assertIsNotNone(rows)
        self.assertEqual(
            ["平台区域", *([""] * (len(WORKBOOK_SHEET.HEADERS) - 1))],
            rows[0],
        )


if __name__ == "__main__":
    unittest.main()
