"""Pinned, private YouTube helpers for Freeofy Desktop. No downloads at app startup."""
# SPDX-License-Identifier: AGPL-3.0-only
import hashlib
import json
import re
import shutil
import tarfile
import tempfile
import zipfile
from pathlib import Path
from urllib.request import urlopen

CACHE = Path(__file__).resolve().parents[1] / ".tools/desktop-deps"
PREFIX = "Freeofy/resources/tools/"
YT = "https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/"
DENO = "https://github.com/denoland/deno/releases/download/v2.9.9/"
FF = ("https://github.com/FFmpeg-Builds/FFmpeg-Builds/releases/download/"
      "autobuild-2026-11-30-12-45/ffmpeg-n9.1-7-gb19b76de55-")
REVISION = "b19b76de5528db185d0887a931957afbb16d3194"
BUILDER = "c749f2e6531ef8ff4b83c5babe7af739d5243aa6"
DOWNLOADS = {
    "win32": [
        (YT + "yt-dlp_win.zip", "838224680e56894d2873fad6441c29a6f52641d96f7ecfd03dd3c799be53a9d7"),
        (DENO + "deno-x86_64-pc-windows-msvc.zip", "efdeb5d780faba02b4af2dddaaae6b360c188f97f0e43774df56e0240b7aeade"),
        (FF + "win64-lgpl-shared-9.1.zip", "6a8af335105d39a89a4314b03d913e5e2d37a54301ba3c88e9d4a02b04fdced7"),
    ],
    "linux": [
        (YT + "yt-dlp_linux.zip", "37490532c844b62736f0625b355ef7af7f9006ffc7a7fcb51a4a0edd07294367"),
        (DENO + "deno-x86_64-unknown-linux-gnu.zip", "96d071a7efe3104f3aab665ea4cfd7be8268a9b0e1ecdb4648b0108da91dd909"),
        (FF + "linux64-lgpl-shared-9.1.tar.xz", "aa4a7da5ba80ffa819dd4eed785a40a5b3e28b513d72e48670208ec8f2afbbfc"),
    ],
}
NOTICES = {
    "Deno-LICENSE.txt": ("https://raw.githubusercontent.com/denoland/deno/v2.9.9/LICENSE.md",
                         "f62497fffecc0852960c8d3e6934b9db86d16396e9b604072e923892cae3a588"),
    "yt-dlp-LICENSE.txt": ("https://raw.githubusercontent.com/yt-dlp/yt-dlp/2026.12.12/LICENSE",
                           "7e12e5df4bae12cb21581ba157ced20e1986a0508dd10d0e8a4ab9a4cf94e85c"),
    "COPYING.GPLv3": ("https://raw.githubusercontent.com/FFmpeg/FFmpeg/" + REVISION + "/COPYING.GPLv3",
                      "8ceb4b9ee5adedde47b31e975c1d90c73ad27b6b165a1dcd80c7c545eb65b903"),
}
SOURCES = {
    "FFmpeg-" + REVISION + ".tar.gz": ("https://codeload.github.com/FFmpeg/FFmpeg/tar.gz/" + REVISION,
                                       "aab7b57247ee1720666494eb857fe779e43ff41284c897ac08f9b64de5b0b3e5"),
    "FFmpeg-Builds-" + BUILDER + ".tar.gz": ("https://codeload.github.com/FFmpeg-Builds/FFmpeg-Builds/tar.gz/" + BUILDER,
                                             "ab069bc6e1e6929c1693620ce5c1d183994b3695ddfecb2709af214833486f17"),
    "yt-dlp-2026.12.12.tar.gz": (YT + "yt-dlp.tar.gz", "8376e3b29d340851a8e17fe1d061dc78c9e9ff137f0e3bc21581105039acec25"),
    "yt_dlp_ejs-0.9.0.tar.gz": ("https://files.pythonhosted.org/packages/27/96/c5f49d5956321b53527da3081dba59f09b9485916e03208a66456045b734/yt_dlp_ejs-0.9.0.tar.gz",
                                "2a2c83c142f2db31bb088bbd40eb29ea3cd4740d501d7d4d895a7d29f3582561"),
    "mutagen-1.48.1.tar.gz": ("https://files.pythonhosted.org/packages/df/70/1675da133ea92227da41bf5b24e1c66be597ff736a1533ade41da986852f/mutagen-1.48.1.tar.gz",
                              "8f95637ab9f6f305cec6bd1294e197debe207998e3e068596563c74f86b0a173"),
    "certifi-2026.11.20.tar.gz": ("https://files.pythonhosted.org/packages/51/33/4cd27639502f010084bcef7a2036391dd637439901341ce1a530f36f6e51/certifi-2026.11.20.tar.gz",
                                  "af1cb240a8133f105aa52684a3a3258339d7f2fd0bd4e2812698ff5cf5588c4e"),
}


def fetch(url, expected):
    def verify(file):
        with file.open("rb") as src:
            if hashlib.file_digest(src, "sha256").hexdigest() != expected:
                raise ValueError(f"Unexpected SHA-256 for {url}")

    CACHE.mkdir(parents=True, exist_ok=True)
    file = CACHE / expected
    if file.exists():
        verify(file)
    else:
        with tempfile.TemporaryDirectory(dir=CACHE) as tmp:
            part = Path(tmp) / "download"
            with urlopen(url, timeout=180) as src, part.open("wb") as out:
                shutil.copyfileobj(src, out)
            verify(part)
            part.replace(file)
    return file


def ffmpeg_files(archive, windows):
    # Ship only the two commands, their shared libraries and the upstream license.
    if windows:
        with zipfile.ZipFile(archive) as z:
            for entry in z.namelist():
                name = entry.partition("/")[2]
                if name == "LICENSE.txt":
                    yield "FFmpeg-LICENSE.txt", z.read(entry)
                elif re.fullmatch(r"bin/((ffmpeg|ffprobe)\.exe|(av[a-z]+|sw[a-z]+)-\d+\.dll)", name):
                    yield name, z.read(entry)
    else:
        with tarfile.open(archive, "r|xz") as tar:
            for entry in tar:
                if not entry.isfile():
                    continue
                name = entry.name.partition("/")[2]
                # The programs use $ORIGIN/../lib. Store real files under their
                # SONAMEs instead of relying on symlink support during packaging.
                lib = re.fullmatch(r"(lib/lib(?:av|sw)[a-z]+\.so\.\d+)\.\d+\.\d+", name)
                if name == "LICENSE.txt":
                    yield "FFmpeg-LICENSE.txt", tar.extractfile(entry).read()
                elif lib or name in ("bin/ffmpeg", "bin/ffprobe"):
                    yield lib[1] if lib else name, tar.extractfile(entry).read()


def tool_files(platform):
    windows = platform == "win32"
    suffix = ".exe" if windows else ""
    yt, deno, ffmpeg = [fetch(*source) for source in DOWNLOADS[platform]]
    with zipfile.ZipFile(yt) as z:
        yield "yt-dlp" + suffix, z.read("yt-dlp.exe" if windows else "yt-dlp_linux")
        for entry in z.infolist():
            if not entry.is_dir() and entry.filename.startswith("_internal/"):
                yield entry.filename, z.read(entry)
    with zipfile.ZipFile(deno) as z:
        yield "deno" + suffix, z.read("deno" + suffix)
    yield from ffmpeg_files(ffmpeg, windows)
    for name, source in NOTICES.items():
        yield name, fetch(*source).read_bytes()


def executables(platform):
    return {name + (".exe" if platform == "win32" else "") for name in
            ("yt-dlp", "deno", "bin/ffmpeg", "bin/ffprobe")}


def verify_tools(archive, platform):
    required = executables(platform) | NOTICES.keys() | {
        "FFmpeg-LICENSE.txt", "_internal/THIRD_PARTY_LICENSES.txt", "_internal/certifi/cacert.pem",
        "_internal/yt_dlp_ejs/yt/solver/core.min.js", "_internal/yt_dlp_ejs/yt/solver/lib.min.js",
    }
    # Visit members in archive order to avoid re-inflating the Linux tarball.
    names = archive.namelist() if platform == "win32" else archive.getnames()
    missing = {PREFIX + name for name in required}.difference(names)
    if missing:
        raise ValueError(f"Missing tools: {missing}")
    for member in names:
        name = member.removeprefix(PREFIX)
        if name not in required:
            continue
        if platform == "win32":
            src = archive.open(PREFIX + name)
            magic = b"MZ"
        else:
            entry = archive.getmember(PREFIX + name)
            if name in executables(platform) and entry.mode != 0o755:
                raise ValueError(f"Missing execute permission: {name}")
            src = archive.extractfile(entry)
            magic = b"\x7fELF"
        with src:
            head = src.read(4)
            if not head or (name in executables(platform) and not head.startswith(magic)):
                raise ValueError(f"Invalid tool file: {name}")


def write_sources(target):
    with zipfile.ZipFile(target, "w") as z:
        for name, source in SOURCES.items():
            z.write(fetch(*source), name)
        z.write(Path(__file__).with_name("README.md"), "README.md")
        z.write(Path(__file__).with_name("macos.py"), "macos.py")
        z.writestr("downloads.json", json.dumps(DOWNLOADS, indent=2))
