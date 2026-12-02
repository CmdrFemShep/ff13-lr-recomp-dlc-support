"""Find Node >=22 or prepare an official, checksum-pinned portable Windows runtime.

Prints only the executable path to stdout. Downloads stay in ignored out/tools.
SPDX-License-Identifier: GPL-3.0-only
"""
import hashlib
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

NODE_VERSION = "26.14.0"
ARCHIVE = f"node-v{NODE_VERSION}-win-x64.zip"
URL = f"https://nodejs.org/dist/v{NODE_VERSION}/{ARCHIVE}"
SHA256 = "3a86e25cddbf8d669289f91130c59ba6b0d4a0f4726a5a1d85f26ea50806920c"


def usable(executable):
    try:
        result = subprocess.run([str(executable), "--version"], check=True, capture_output=True,
                                text=True, timeout=10)
        return int(result.stdout.strip().lstrip("v").split(".")[0]) >= 22
    except (OSError, ValueError, subprocess.SubprocessError):
        return False


def safe_archive_members(archive):
    prefix = f"node-v{NODE_VERSION}-win-x64/"
    members = archive.infolist()
    if not members or sum(m.file_size for m in members) > 512 * 1024 * 1024:
        raise ValueError("Unexpected Node archive contents")
    for member in members:
        name = member.filename
        parts = name.rstrip("/").split("/")
        if (not name.startswith(prefix) or "\\" in name or ":" in name or
                any(p in ("", ".", "..") for p in parts) or
                ((member.external_attr >> 16) & 0o170000) == 0o120000):
            raise ValueError("Unsafe Node archive member")
    return members


def ensure_node():
    override = os.environ.get("LR_NODE")
    found = override or shutil.which("node")
    if found and usable(found):
        return Path(found).resolve()
    if override:
        raise ValueError("LR_NODE must point to a working Node >=22 executable")
    if os.name != "nt" or platform.machine().lower() not in ("amd64", "x86_64"):
        raise ValueError("Install Node >=22 from https://nodejs.org/en/download or set LR_NODE")
    root = Path(__file__).resolve().parents[1] / "out" / "tools"
    root.mkdir(parents=True, exist_ok=True)
    target = root / f"node-v{NODE_VERSION}-win-x64"
    executable = target / "node.exe"
    if executable.exists():
        if usable(executable):
            return executable
        raise ValueError("The existing portable Node runtime is invalid; remove its out/tools directory and retry")
    with tempfile.TemporaryDirectory(prefix="node-download-", dir=root) as temporary:
        temporary = Path(temporary)
        download = temporary / ARCHIVE
        print(f"Downloading official Node {NODE_VERSION} (checksum pinned)...", file=sys.stderr)
        with urllib.request.urlopen(URL, timeout=60) as response, download.open("wb") as output:
            shutil.copyfileobj(response, output)
        digest = hashlib.sha256()
        with download.open("rb") as downloaded:
            for chunk in iter(lambda: downloaded.read(1024 * 1024), b""):
                digest.update(chunk)
        if digest.hexdigest() != SHA256:
            raise ValueError("Official Node download checksum mismatch")
        with zipfile.ZipFile(download) as archive:
            archive.extractall(temporary, members=safe_archive_members(archive))
        unpacked = temporary / target.name
        if not usable(unpacked / "node.exe"):
            raise ValueError("Downloaded Node runtime could not run")
        unpacked.rename(target)
    return executable


if __name__ == "__main__":
    try:
        print(ensure_node().as_posix())
    except (OSError, ValueError, zipfile.BadZipFile) as error:
        print(f"Node setup failed: {error}", file=sys.stderr)
        sys.exit(1)
