"""Check the installed app's assets. Do not pass the separate androidTest APK."""
from pathlib import Path
from sys import argv
from zipfile import ZipFile

root = Path(__file__).resolve().parents[1]
documents = ["LICENSE", "NOTICE.md", "extractor/LICENSE"]
documents += [p.relative_to(root).as_posix() for p in (root / "LICENSES").glob("*.txt")]
allowed = {"assets/" + name for name in documents} | {
    "assets/PublicSuffixDatabase.list",  # OkHttp public domain suffixes
    "assets/dexopt/baseline.prof", "assets/dexopt/baseline.profm",  # Android startup profiles
}
private = {
    ".mp3", ".m4a", ".aac", ".flac", ".ogg", ".opus", ".wav", ".mp4", ".webm",
    ".m3u", ".m3u8", ".csv", ".tsv", ".db", ".sqlite", ".sqlite3", ".jks",
    ".p12", ".keystore", ".pem", ".key",
}


def check(apk):
    with ZipFile(apk) as package:
        entries = package.namelist()
        if len(entries) != len(set(entries)) or package.testzip() is not None:
            raise ValueError("Invalid or duplicate APK entries")
        for name in entries:
            if name.startswith("assets/") and name not in allowed:
                raise ValueError(f"Unexpected asset, review before shipping: {name}")
            if Path(name).suffix.lower() in private or name.startswith("res/raw/"):
                raise ValueError(f"Review possible bundled media or data: {name}")
        for name in documents:
            binary = package.read("assets/" + name).replace(b"\r\n", b"\n")
            if binary != (root / name).read_bytes().replace(b"\r\n", b"\n"):
                raise ValueError(f"License or notice mismatch: {name}")
    print(f"{Path(apk).name} passed asset and license checks")


if __name__ == "__main__":
    if not argv[1:]:
        raise SystemExit("Usage: python tools/verify_apk.py APP.apk [APP.apk ...]")
    for path in argv[1:]:
        check(path)
