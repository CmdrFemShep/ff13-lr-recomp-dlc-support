"""Host tests for the source builder's ISO and portable tool preflight.
SPDX-License-Identifier: GPL-3.0-only
"""
import hashlib
import importlib.util
import io
from pathlib import Path
import struct
import tempfile
import unittest
import zipfile

TOOLS = Path(__file__).resolve().parents[2] / "tools"


def module(name):
    spec = importlib.util.spec_from_file_location(name, TOOLS / (name + ".py"))
    value = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(value)
    return value


iso_check = module("verify_usa_iso")
node_setup = module("ensure_node")


def fake_iso(destination, name="default.xex", declared_size=None, duplicate=False):
    content = b"synthetic executable fixture, not game data"
    data = bytearray(40 * 2048)
    descriptor = 32 * 2048
    data[descriptor:descriptor + 20] = b"MICROSOFT*XBOX*MEDIA"
    struct.pack_into("<II", data, descriptor + 20, 34, 2048)
    directory = 34 * 2048
    encoded = name.encode("ascii")
    struct.pack_into("<HHIIBB", data, directory, 0, 16 if duplicate else 0, 36,
                     len(content) if declared_size is None else declared_size, 0, len(encoded))
    data[directory + 14:directory + 14 + len(encoded)] = encoded
    if duplicate:
        struct.pack_into("<HHIIBB", data, directory + 64, 0, 0, 36, len(content), 0, len(encoded))
        data[directory + 78:directory + 78 + len(encoded)] = encoded
    data[36 * 2048:36 * 2048 + len(content)] = content
    destination.write_bytes(data)
    return hashlib.sha256(content).hexdigest()


class IsoTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.iso = Path(self.temporary.name) / "owned game.iso"

    def tearDown(self):
        self.temporary.cleanup()

    def test_exact_executable_and_safe_paths(self):
        expected = fake_iso(self.iso)
        result = iso_check.inspect_iso(self.iso, expected)
        self.assertEqual(result["executableSha256"], expected)
        self.assertEqual(result["titleId"], "5351081B")
        self.assertIsNone(result["titleUpdate"])

    def test_wrong_executable_is_rejected(self):
        fake_iso(self.iso)
        with self.assertRaisesRegex(ValueError, "does not match"):
            iso_check.inspect_iso(self.iso)

    def test_extraction_traversal_is_rejected(self):
        expected = fake_iso(self.iso, "../escape")
        with self.assertRaisesRegex(ValueError, "Unsafe"):
            iso_check.inspect_iso(self.iso, expected)

    def test_case_insensitive_duplicate_is_rejected(self):
        expected = fake_iso(self.iso, duplicate=True)
        with self.assertRaisesRegex(ValueError, "Duplicate"):
            iso_check.inspect_iso(self.iso, expected)

    def test_truncated_range_is_rejected(self):
        expected = fake_iso(self.iso, declared_size=1 << 20)
        with self.assertRaisesRegex(ValueError, "exceeds"):
            iso_check.inspect_iso(self.iso, expected)

    def test_missing_executable_is_rejected(self):
        expected = fake_iso(self.iso, "other.bin")
        with self.assertRaisesRegex(ValueError, "no root"):
            iso_check.inspect_iso(self.iso, expected)

    def test_extraction_repairs_a_truncated_cache_and_verifies_receipt(self):
        expected = fake_iso(self.iso)
        destination = Path(self.temporary.name) / "local extraction"
        destination.mkdir()
        (destination / "default.xex").write_bytes(b"partial")
        result = iso_check.inspect_iso(self.iso, expected, destination)
        self.assertEqual(result["extractedFiles"], 1)
        self.assertEqual(iso_check.validate_extraction(destination, expected), 1)
        (destination / "default.xex").write_bytes(b"truncated")
        with self.assertRaisesRegex(ValueError, "incomplete"):
            iso_check.validate_extraction(destination, expected)
        iso_check.inspect_iso(self.iso, expected, destination)
        self.assertEqual(iso_check.validate_extraction(destination, expected), 1)

    def test_windows_device_paths_are_rejected_before_extraction(self):
        for name in ("CON", "nul.txt", "a/b.", "a:stream", "a/*"):
            with self.subTest(name=name), self.assertRaises(ValueError):
                iso_check.safe_relative(name)


class ToolArchiveTests(unittest.TestCase):
    def archive(self, name, symlink=False):
        stream = io.BytesIO()
        with zipfile.ZipFile(stream, "w") as archive:
            info = zipfile.ZipInfo(name)
            if symlink:
                info.external_attr = 0o120777 << 16
            archive.writestr(info, b"synthetic tool archive fixture")
        stream.seek(0)
        return zipfile.ZipFile(stream)

    def test_official_layout_is_accepted(self):
        with self.archive(f"node-v{node_setup.NODE_VERSION}-win-x64/node.exe") as archive:
            self.assertEqual(len(node_setup.safe_archive_members(archive)), 1)

    def test_traversal_and_links_are_rejected(self):
        for name, symlink in [("../escape", False),
                              (f"node-v{node_setup.NODE_VERSION}-win-x64/../escape", False),
                              (f"node-v{node_setup.NODE_VERSION}-win-x64/node.exe", True)]:
            with self.subTest(name=name, symlink=symlink):
                with self.archive(name, symlink) as archive, self.assertRaises(ValueError):
                    node_setup.safe_archive_members(archive)


if __name__ == "__main__":
    unittest.main()
