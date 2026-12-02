"""Verify the supported executable and safe extraction paths without extracting an ISO.

Usage: python -I tools/verify_usa_iso.py /path/to/your/Lightning_Returns_USA.iso
SPDX-License-Identifier: GPL-3.0-only
"""
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import sys

EXPECTED_XEX_SHA256 = "52d3c11378fa041e086dabfd79994e7eaa63e47f28e5c98878c71573823d5afb"


def safe_relative(name):
    if not isinstance(name, str) or not name:
        raise ValueError("Unsafe extraction path in the ISO")
    for part in name.split("/"):
        if (not part or part in (".", "..") or any(ord(c) < 32 or ord(c) == 127 for c in part)
                or any(c in part for c in '\\:*?"<>|') or part.endswith((".", " "))
                or re.match(r"^(con|prn|aux|nul|com[1-9]|lpt[1-9])(?:\.|$)", part, re.I)):
            raise ValueError("Unsafe extraction path in the ISO")
    return name


def inside(root, name):
    target = root.joinpath(*safe_relative(name).split("/"))
    if root not in target.resolve().parents or target.is_symlink():
        raise ValueError("Extraction target escapes the generated game folder")
    return target


def inspect_iso(iso_path, expected_sha256=EXPECTED_XEX_SHA256, extract_to=None):
    spec = importlib.util.spec_from_file_location("lr_xdvdfs", Path(__file__).with_name("xdvdfs.py"))
    reader = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(reader)
    volume = reader.Vol(str(iso_path))
    try:
        iso_size = Path(iso_path).stat().st_size
        names, executable, entries = set(), None, []
        for name, sector, size, directory in volume.entries():
            safe_relative(name)
            key = name.casefold()
            if key in names:
                raise ValueError("Duplicate extraction path in the ISO")
            names.add(key)
            entries.append((name, sector, size, directory))
            offset = volume.base + sector * reader.SECTOR
            if offset < 0 or size < 0 or offset + size > iso_size:
                raise ValueError("File or directory range exceeds the ISO")
            if key == "default.xex" and not directory:
                if size > 64 * 1024 * 1024:
                    raise ValueError("Unexpected executable size")
                data = volume.read(sector, size)
                if len(data) != size:
                    raise ValueError("Truncated executable")
                executable = (size, hashlib.sha256(data).hexdigest())
        if executable is None:
            raise ValueError("The ISO has no root default.xex")
        if executable[1] != expected_sha256:
            raise ValueError("The executable does not match the USA disc (XEX 0.0.0.8, no title update)")
        result = {"titleId": "5351081B", "mediaId": "4A99274C", "xexVersion": "0.0.0.8",
                  "titleUpdate": None, "executableBytes": executable[0], "executableSha256": executable[1]}
        if extract_to is not None:
            root = Path(extract_to).resolve()
            root.mkdir(parents=True, exist_ok=True)
            # Complete the source census and check every destination before writes.
            for name, _, _, _ in entries:
                inside(root, name)
            files = []
            for entry in entries:
                name, sector, size, directory = entry
                target = inside(root, name)
                if directory:
                    target.mkdir(parents=True, exist_ok=True)
                    continue
                matches = target.is_file() and target.stat().st_size == size
                if matches and name.casefold() == "default.xex":
                    matches = hashlib.sha256(target.read_bytes()).hexdigest() == expected_sha256
                if not matches:
                    target.parent.mkdir(parents=True, exist_ok=True)
                    # Write to a sibling first: an interruption cannot leave a
                    # final file with its expected size but incomplete contents.
                    temporary = target.with_name(target.name + ".lr-extract-part")
                    if temporary.is_symlink() or (temporary.exists() and not temporary.is_file()):
                        raise ValueError("Unsafe temporary extraction path")
                    volume.f.seek(volume.base + sector * reader.SECTOR)
                    with temporary.open("wb") as output:
                        left = size
                        while left:
                            chunk = volume.f.read(min(left, 8 << 20))
                            if not chunk:
                                raise ValueError("Truncated file during extraction")
                            output.write(chunk)
                            left -= len(chunk)
                    temporary.replace(target)
                files.append({"path": name, "size": size})
            receipt = root / ".lr-extraction-complete.json"
            if receipt.is_symlink():
                raise ValueError("Unsafe extraction receipt")
            receipt.write_text(json.dumps({"format": 1, "base": result, "files": files}, indent=2) + "\n", encoding="utf-8")
            validate_extraction(root, expected_sha256)
            result["extractedFiles"] = len(files)
        return result
    finally:
        volume.f.close()


def validate_extraction(root, expected_sha256=EXPECTED_XEX_SHA256):
    root = Path(root).resolve()
    receipt = root / ".lr-extraction-complete.json"
    if receipt.is_symlink():
        raise ValueError("Unsafe extraction receipt")
    record = json.loads(receipt.read_text(encoding="utf-8"))
    if record.get("format") != 1 or record.get("base", {}).get("executableSha256") != expected_sha256:
        raise ValueError("Extraction receipt does not match the supported game")
    rows = record.get("files")
    if not isinstance(rows, list) or not 1 <= len(rows) <= 100000:
        raise ValueError("Invalid extraction receipt")
    seen = set()
    for row in rows:
        name, size = row["path"], row["size"]
        target = inside(root, name)
        if name.casefold() in seen or type(size) is not int or size < 0:
            raise ValueError("Invalid extraction receipt entry")
        seen.add(name.casefold())
        if not target.is_file() or target.stat().st_size != size:
            raise ValueError("The game extraction is incomplete; rerun with your ISO")
    executable = inside(root, "default.xex")
    if hashlib.sha256(executable.read_bytes()).hexdigest() != expected_sha256:
        raise ValueError("The extracted executable does not match the supported game")
    return len(rows)


def main():
    try:
        if len(sys.argv) == 3 and sys.argv[1] == "--verify-extracted":
            print(f"Verified {validate_extraction(sys.argv[2])} extracted game files.")
        elif len(sys.argv) == 4 and sys.argv[2] == "--extract-to":
            print(json.dumps(inspect_iso(sys.argv[1], extract_to=sys.argv[3]), indent=2))
        elif len(sys.argv) == 2:
            print(json.dumps(inspect_iso(sys.argv[1]), indent=2))
        else:
            print("Usage: verify_usa_iso.py ISO [--extract-to DIRECTORY] | --verify-extracted DIRECTORY", file=sys.stderr)
            return 2
        return 0
    except (OSError, ValueError, KeyError, TypeError, RecursionError, SystemExit) as error:
        print(f"ISO verification failed: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
