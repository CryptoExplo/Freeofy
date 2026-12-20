"""Create a source archive from an explicit release file list. Run after the checks in README."""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

root = Path(__file__).resolve().parents[1]
target = root / "dist/Freeofy-source-0.1.13.zip"
target.parent.mkdir(exist_ok=True)
entries = """
.gitattributes .gitignore AGENTS.md LICENSE README.md FREEOFY_UPDATE.md DEVELOPMENT_PLAN.md NOTICE.md PRIVACY.md
build.gradle.kts gradle.properties gradlew gradlew.bat settings.gradle.kts settings-gradle.lockfile
app/build.gradle.kts app/gradle.lockfile extractor/build.gradle.kts extractor/LICENSE
tools/verify_sources.py tools/verify_apk.py tools/package_source.py
""".split()
for directory in ("app/src", "app/schemas", "extractor/src", "gradle", "fastlane", "fdroid", "verification", "LICENSES"):
    entries.extend(p.relative_to(root).as_posix() for p in (root / directory).rglob("*") if p.is_file())

with ZipFile(target, "w") as archive:
    for entry in sorted(entries):
        path = root / entry
        if path.resolve() != path or not path.is_file() or path.suffix.lower() in {
            ".key", ".keystore", ".jks", ".apk", ".idsig", ".mp4", ".webm", ".mp3", ".class", ".so", ".p12"
        } or (path.suffix.lower() == ".m4a" and entry != "app/src/androidTest/assets/tone.m4a"):
            raise ValueError(entry)
        meta = ZipInfo("Freeofy/" + entry)
        meta.create_system = 3
        meta.external_attr = (0o100755 if entry == "gradlew" else 0o100644) << 16
        archive.writestr(meta, path.read_bytes(), compress_type=ZIP_DEFLATED)
with ZipFile(target) as verify:
    assert verify.testzip() is None
    assert "Freeofy/verification/REPORT.md" in verify.namelist()
    assert len(entries) == len(set(verify.namelist()))
print(target.name, len(entries), "files checked")
