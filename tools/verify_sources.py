"""Verify the two vendored source trees against the exact upstream ZIPs. Python 3.11+."""
import hashlib
import io
from pathlib import Path
from urllib.request import urlopen
from zipfile import ZipFile
import sys

ROOT = Path(__file__).resolve().parents[1]
REVISIONS = [
    ("NewPipeExtractor", "6ce85c1af05bbb854bae73f8936fd9f75bb8f9e1",
     "323dfa1f90af0fdb98e6d88f0a2db803028ed53ab57c295b4274733188848798",
     ["extractor/src/main/", "timeago-parser/src/main/"]),
    ("nanojson", "e9d656ddb49a412a5a0a5d5ef20ca7ef09549996",
     "1c1beef8184bd10709e12b7875437e18f96b3b72c574f3bb924afd38a30b90e8",
     ["src/main/"]),
]
expected = set()
for n, (repo, rev, sha, prefixes) in enumerate(REVISIONS):
    url = f"https://codeload.github.com/TeamNewPipe/{repo}/zip/{rev}"
    data = Path(sys.argv[n + 1]).read_bytes() if len(sys.argv) > 1 else urlopen(url, timeout=90).read()
    if hashlib.sha256(data).hexdigest() != sha:
        sys.exit(f"Archive digest changed for {repo}. Inspect the upstream source before updating pins.")
    with ZipFile(io.BytesIO(data)) as archive:
        for entry in archive.infolist():
            rel = entry.filename.partition("/")[2]
            if entry.is_dir() or not any(rel.startswith(p) for p in prefixes):
                continue
            dst = ROOT / "extractor/src/main" / rel.split("src/main/", 1)[1]
            if not dst.is_file() or dst.read_bytes() != archive.read(entry):
                sys.exit(f"Source mismatch in {dst}")
            expected.add(dst)
    print(repo, rev, "verified")
actual = {p for p in (ROOT / "extractor/src/main").rglob("*") if p.is_file()}
if actual != expected:
    sys.exit(f"Unexpected files {actual - expected}")
print(len(expected), "source files verified")
