"""Build the two portable distributions using Python 3.11+ after npm ci."""
import argparse
import gzip
import hashlib
import io
import json
import shutil
import subprocess
import tarfile
import tempfile
import zipfile
from pathlib import Path
from urllib.request import urlopen
from bundled_tools import PREFIX, executables, tool_files, verify_tools, write_sources
from web_assets import shared_files

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
DIST = ROOT / "dist"
ELECTRON = "45.8.2"
RUNTIMES = {
    "win32": "995589212d0daceb6e37e828dcc565765c343aba9bf2b7acbc4f912c8b1be3b3",
    "linux": "fac4e412c83c71d4fe78c098aba46486db84e76e7511bce28dfe914ee2c737a3",
}
APP = ["index.html", "style.css", "mark.svg", "player.js", "main.cjs",
       "preload.cjs", "library.cjs", "package.json", "media-files.cjs",
       "pairing.cjs", "youtube.cjs", "sync.cjs", "transfers.cjs", "backup.cjs",
       "wifi.cjs", "imports.cjs", "settings.js", "settings.css", "migration.js",
       "updates.cjs", "updates.js", "covers.cjs", "iphone.js"]


def digest(file):
    with file.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def runtime(platform):
    filename = f"electron-v{ELECTRON}-{platform}-x64.zip"
    cache = ROOT / ".tools" / filename
    if not cache.exists():
        cache.parent.mkdir(exist_ok=True)
        url = f"https://github.com/electron/electron/releases/download/v{ELECTRON}/{filename}"
        tmp = cache.with_suffix(".part")
        with urlopen(url, timeout=120) as response, tmp.open("wb") as f:
            shutil.copyfileobj(response, f)
        if digest(tmp) != RUNTIMES[platform]:
            raise ValueError("Unexpected runtime digest")
        tmp.replace(cache)
    if digest(cache) != RUNTIMES[platform]:
        raise ValueError(f"Unexpected runtime digest in {cache}")
    return cache


def app_files():
    # Never copy the working directory or an entire node_modules tree.
    yield "Readme.txt", HERE / "README.md"
    prefix = "resources/app/"
    yield prefix + "LICENSE.txt", ROOT / "LICENSE"
    for name, file in shared_files():
        yield prefix + name, file
    for name in APP:
        yield prefix + name, HERE / name
    packages = json.loads((HERE / "package-lock.json").read_text())["packages"]
    for name, info in sorted(packages.items()):
        if not name or info.get("dev"):
            continue
        directory = HERE / name
        manifest = json.loads((directory / "package.json").read_text(encoding="utf8"))
        if manifest["version"] != info["version"]:
            raise ValueError(f"Run npm ci in desktop for {name}")
        if name == "node_modules/qrcode-generator":
            # Upstream includes its notice in the JS file. Exclude experiments and tests.
            for filename in ("package.json", "dist/qrcode.js"):
                yield prefix + name + "/" + filename, directory / filename
            yield prefix + name + "/LICENSE", HERE / "qrcode-MIT.txt"
            continue
        if not list(directory.glob("LICENSE*")):
            raise ValueError(f"Run npm ci in desktop for {name}")
        for file in sorted(directory.rglob("*"), key=lambda p: p.as_posix()):
            if not file.is_file() or "node_modules" in file.relative_to(directory).parts:
                continue
            if file.suffix in (".js", ".cjs") or file.name in ("package.json", "LICENSE", "LICENSE.txt", "LICENSE.md"):
                yield prefix + file.relative_to(HERE).as_posix(), file


def contents(platform):
    with zipfile.ZipFile(runtime(platform)) as archive:
        for entry in archive.infolist():
            if entry.is_dir() or entry.filename == "resources/default_app.asar":
                continue
            name = {"electron.exe": "Freeofy.exe", "electron": "Freeofy"}.get(entry.filename, entry.filename)
            mode = 0o755 if (entry.external_attr >> 16) & 0o111 else 0o644
            if name == "Freeofy.exe":
                with tempfile.TemporaryDirectory() as tmp:
                    exe = Path(archive.extract(entry, tmp))
                    subprocess.run(["node", str(HERE / "windows-brand.cjs"), str(exe)], check=True)
                    with exe.open("rb") as src:
                        yield "Freeofy/" + name, mode, exe.stat().st_size, src
                continue
            with archive.open(entry) as src:
                yield "Freeofy/" + name, mode, entry.file_size, src
    for name, file in app_files():
        data = file.read_bytes().replace(b"\r\n", b"\n")
        yield "Freeofy/" + name, 0o644, len(data), io.BytesIO(data)
    # Preserve binary bytes, including all helpers, their dependencies and notices.
    for name, data in tool_files(platform):
        yield PREFIX + name, 0o755 if name in executables(platform) else 0o644, len(data), io.BytesIO(data)


def build(platform):
    if platform == "win32":
        out = DIST / "Freeofy-Windows-x64.zip"
        with zipfile.ZipFile(out, "w") as archive:
            for name, _, size, src in contents(platform):
                entry = zipfile.ZipInfo(name)
                entry.compress_type = zipfile.ZIP_DEFLATED
                entry.file_size = size
                with archive.open(entry, "w") as dest:
                    shutil.copyfileobj(src, dest)
    else:
        out = DIST / "Freeofy-Linux-x64.tar.gz"
        with out.open("wb") as dest, gzip.GzipFile(filename="", mode="wb", fileobj=dest, mtime=0,
                                                   compresslevel=6) as stream, \
                tarfile.open(fileobj=stream, mode="w|") as archive:
            for name, mode, size, src in contents(platform):
                entry = tarfile.TarInfo(name)
                entry.size = size
                entry.mode = mode
                archive.addfile(entry, src)
    return out


def verify(file):
    if file.suffix == ".zip":
        with zipfile.ZipFile(file) as archive:
            assert archive.testzip() is None
            names = archive.namelist()
            assert archive.read("Freeofy/Freeofy.exe")[:2] == b"MZ"
            verify_tools(archive, "win32")
    else:
        with tarfile.open(file) as archive:
            names = archive.getnames()
            assert archive.getmember("Freeofy/Freeofy").mode == 0o755
            assert archive.extractfile("Freeofy/Freeofy").read(4) == b"\x7fELF"
            verify_tools(archive, "linux")
    assert len(set(names)) == len(names)
    assert all("Freeofy/" + name in names for name, _ in app_files())
    assert {"Freeofy/LICENSE", "Freeofy/LICENSES.chromium.html"} <= set(names)
    assert all("/test/" not in name and not name.endswith((".asar", ".mp3", ".mp4", ".m4a",
               ".webm", ".wav", ".csv", ".db", ".jks", ".pem", ".key", ".keystore")) for name in names
               if name != PREFIX + "_internal/certifi/cacert.pem")  # Public trust roots from the pinned yt-dlp build.


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", choices=RUNTIMES, help="Only get and verify the runtime for testing")
    args = parser.parse_args()
    if args.runtime:
        print(runtime(args.runtime))
    else:
        DIST.mkdir(exist_ok=True)
        write_sources(DIST / "Freeofy-Tool-Sources.zip")
        checksums = ""
        for platform in RUNTIMES:
            artifact = build(platform)
            verify(artifact)
            line = f"{digest(artifact)}  {artifact.name}\n"
            print(line, end="", flush=True)
            checksums += line
        (DIST / "Freeofy-Desktop-SHA256SUMS.txt").write_text(checksums, encoding="ascii", newline="\n")
