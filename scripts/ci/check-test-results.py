#!/usr/bin/env python3
"""Fail if reports are missing, empty, failed, or contain no executed tests."""
import pathlib
import sys
import xml.etree.ElementTree as ET

root = pathlib.Path(sys.argv[1])
files = sorted(root.rglob("TEST-*.xml"))
if not files:
    sys.exit(f"No JUnit XML reports in {root}")
total = failures = skipped = 0
for path in files:
    tree = ET.parse(path)
    cases = tree.findall(".//testcase")
    total += len(cases)
    failures += sum(c.find("failure") is not None or c.find("error") is not None for c in cases)
    skipped += sum(c.find("skipped") is not None for c in cases)
print(f"Tests: {total}; failed: {failures}; skipped: {skipped}")
if total <= skipped or failures:
    sys.exit(1)
