"""Build an ad-hoc signed Mac disk image, normally on a native runner."""
# SPDX-License-Identifier: AGPL-3.0-only
import argparse
import json
import platform
import plistlib
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path

from build import app_files, DIST, ELECTRON, HERE
from bundled_tools import fetch, NOTICES, SOURCES, YT, DENO, REVISION

ARCH = {"arm64": "arm64", "x86_64": "x64"}[platform.machine()]
HOST = ARCH
RUNTIME = {
    "arm64": "4b70082b29acbb746d1a0d4f20290ca7f988f2c07a29a2082b2b3b88bac79b1e",
    "x64": "5f24b6b10fdc4c40ca1ff4927cc4f7f29a3743f63230a4970d10c282f5b8ab2f",
}
DENO_MAC = {
    "arm64": ("aarch64", "09a92f9c78ae8f6215631156dd5585f038aa81f9e20d185d6f8a7dcfe925e17f"),
    "x64": ("x86_64", "a9b39ef1fb1839eb3a5c37573f3967ce43be4ea0cc0592cacec7a924b2f9e6cb"),
}


def run(*args, cwd=None):
    subprocess.run(args, check=True, cwd=cwd)


def tools(work, target):
    target.mkdir()
    yt = fetch(YT + "yt-dlp_macos.zip", "29148ce37b511c90c7df1972b0c42746b20eef22dfc307224a1364ca3b5e1991")
    run("ditto", "-x", "-k", yt, target)
    (target / "yt-dlp_macos").rename(target / "yt-dlp")
    cpu, digest = DENO_MAC[ARCH]
    with zipfile.ZipFile(fetch(DENO + f"deno-{cpu}-apple-darwin.zip", digest)) as z:
        z.extract("deno", target)
    (target / "deno").chmod(0o755)
    for name, source in NOTICES.items():
        shutil.copyfile(fetch(*source), target / name)
    # Use the same pinned source offered alongside the other platforms.
    ff = work / "ffmpeg"
    ff.mkdir()
    run("tar", "-xzf", fetch(*SOURCES[f"FFmpeg-{REVISION}.tar.gz"]), "--strip-components=1", "-C", ff)
    cross = [] if ARCH == HOST else [
        "--enable-cross-compile", "--arch=arm64", "--target-os=darwin",
        "--cc=clang -arch arm64", "--ld=clang -arch arm64", "--disable-asm",
    ]
    run("./configure", *cross, "--disable-autodetect", "--disable-doc", "--disable-debug",
        "--disable-x86asm", "--disable-network", "--disable-everything", "--disable-ffplay",
        "--enable-protocol=file,pipe", "--enable-indev=lavfi",
        "--enable-filter=color,anullsrc,format,aformat,aresample,scale,null,anull,trim,atrim",
        "--enable-decoder=wrapped_avframe,rawvideo,pcm_u8,mpeg4,aac,opus,h264,vp9,av1,mp3,flac",
        "--enable-encoder=mpeg4,aac", "--enable-parser=aac,h264,vp9,av1,opus,mpegaudio",
        "--enable-muxer=mov,mp4,ipod,matroska,webm,adts,null",
        "--enable-demuxer=mov,matroska,aac,mp3,ogg,flac,mpegts",
        "--enable-bsf=aac_adtstoasc,extract_extradata", cwd=ff)
    run("make", "-j4", "ffmpeg", "ffprobe", cwd=ff)
    (target / "bin").mkdir()
    for name in ["ffmpeg", "ffprobe"]:
        shutil.copy2(ff / name, target / "bin" / name)
    for name in ["LICENSE.md", "COPYING.LGPLv2.1", "COPYING.LGPLv3"]:
        shutil.copyfile(ff / name, target / name)


def package(work):
    name = f"electron-v{ELECTRON}-darwin-{ARCH}.zip"
    runtime = fetch(f"https://github.com/electron/electron/releases/download/v{ELECTRON}/{name}", RUNTIME[ARCH])
    run("ditto", "-x", "-k", runtime, work)
    image = work / "image"
    image.mkdir()
    app = image / "Freeofy.app"
    (work / "Electron.app").rename(app)
    contents = app / "Contents"
    resources = contents / "Resources"
    (resources / "default_app.asar").unlink()
    for notice in ["LICENSE", "LICENSES.chromium.html"]:
        shutil.copyfile(work / notice, resources / notice)
    for relative, src in app_files():
        dest = resources / relative.removeprefix("resources/")
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(src, dest)
    tools(work, resources / "tools")
    info = contents / "Info.plist"
    data = plistlib.loads(info.read_bytes())
    version = json.loads((HERE / "package.json").read_text())["version"]
    data.update(CFBundleIdentifier="org.freeofy.desktop", CFBundleDisplayName="Freeofy",
                CFBundleName="Freeofy", CFBundleVersion=version, CFBundleShortVersionString=version,
                CFBundleIconFile="Freeofy.icns", NSLocalNetworkUsageDescription="Sync your music with your phone on this network.")
    info.write_bytes(plistlib.dumps(data))
    shutil.copyfile(HERE / "Freeofy.icns", resources / "Freeofy.icns")
    # Electron's zip may only carry linker signatures. Seal each nested bundle
    # inside out so its Resources are covered before signing the outer app.
    frameworks = contents / "Frameworks"
    nested = [p for p in frameworks.rglob("*") if not p.is_symlink() and
              (p.suffix in {".dylib", ".app", ".framework", ".xpc"} or
               p.name in {"app_shim_loader", "chrome_crashpad_handler", "ShipIt"})]
    for item in sorted(nested, key=lambda p: len(p.parts), reverse=True) + [app]:
        run("codesign", "--force", "--sign", "-", item)
    run("codesign", "--verify", "--deep", "--strict", app)
    if ARCH == HOST:
        run("node", HERE / "test/check-tools.cjs", resources)
    else:
        # Intel cannot execute the Apple silicon binaries. Check their slices
        # and signatures here, then test the mounted JS with native Electron.
        for file in ["MacOS/Electron", "Resources/tools/deno", "Resources/tools/yt-dlp",
                     "Resources/tools/bin/ffmpeg", "Resources/tools/bin/ffprobe"]:
            run("lipo", contents / file, "-verify_arch", "arm64")
            run("codesign", "--verify", "--all-architectures", contents / file)
    (image / "Applications").symlink_to("/Applications")
    DIST.mkdir(exist_ok=True)
    run("hdiutil", "create", "-ov", "-volname", "Freeofy", "-srcfolder", image,
        "-format", "UDZO", DIST / f"Freeofy-macOS-{ARCH}.dmg")


if __name__ == "__main__":
    if platform.system() != "Darwin":
        raise SystemExit("Build on macOS")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--arm64", action="store_true", help="Target Apple silicon even on an Intel Mac")
    if parser.parse_args().arm64:
        ARCH = "arm64"
    with tempfile.TemporaryDirectory() as tmp:
        package(Path(tmp).resolve())
