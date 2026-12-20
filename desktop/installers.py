"""Package the validated portable payload for the current host."""
# SPDX-License-Identifier: AGPL-3.0-only
import os
import subprocess
import tarfile
import tempfile
import zipfile
from pathlib import Path
from build import DIST, HERE, digest, verify

def package(windows):
    archive = DIST / ("Freeofy-Windows-x64.zip" if windows else "Freeofy-Linux-x64.tar.gz")
    verify(archive)
    with tempfile.TemporaryDirectory() as work:
        with (zipfile.ZipFile(archive) if windows else tarfile.open(archive)) as source:
            if windows:
                source.extractall(work)
            else:
                source.extractall(work, filter="data")
        root = Path(work) / "Freeofy"
        (root / "resources" / "distribution").write_text("nsis" if windows else "appimage")
        if not windows:
            # Preserve Chromium's sandbox instead of falling back to --no-sandbox.
            launcher = root / "AppRun"
            launcher.write_text('#!/bin/sh\nexec "$APPDIR/Freeofy" "$@"\n')
            launcher.chmod(0o755)
        subprocess.run(["node", "node_modules/electron-builder/cli.js",
                        "--win" if windows else "--linux", "--x64", "--publish", "never",
                        "--prepackaged", str(root)], cwd=HERE, check=True)
    out = DIST / ("Freeofy-Setup.exe" if windows else "Freeofy.AppImage")
    with out.open("rb") as f:
        assert f.read(2 if windows else 4) == (b"MZ" if windows else b"\x7fELF")
    return f"{digest(out)}  {out.name}\n"

if __name__ == "__main__":
    sums = DIST / "Freeofy-Desktop-SHA256SUMS.txt"
    original = sums.read_text().splitlines()[:2]
    additions = package(os.name == "nt")
    sums.write_text("\n".join(original) + "\n" + additions, encoding="ascii", newline="\n")
    print(additions)
