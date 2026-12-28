"""Assemble only the PWA shell for Pages. Run npm ci --ignore-scripts in desktop first."""
# SPDX-License-Identifier: AGPL-3.0-only
import hashlib
import json
from pathlib import Path
import shutil
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
sys.path.insert(0, str(ROOT / "desktop"))
from web_assets import shared_files, MODULES

OUT = ROOT / "dist/web"
OUT.mkdir(parents=True, exist_ok=True)
files = {name: HERE / name for name in ["index.html", "app.webmanifest", "app.js", "sync.js", "music.js", "streams.js", "style.css",
                                        "icon-180.png", "icon-192.png", "icon-512.png"]}
files.update(shared_files())
files["jsQR.js"] = MODULES / "jsqr/dist/jsQR.js"
files["jsQR-LICENSE.txt"] = MODULES / "jsqr/LICENSE"
files["LICENSE.txt"] = ROOT / "LICENSE"
revision = hashlib.sha256()
for name, file in files.items():
    shutil.copyfile(file, OUT / name)
    revision.update(file.read_bytes())
worker = (HERE / "worker.js").read_text(encoding="utf8")
revision.update(worker.encode())
(OUT / "worker.js").write_text("const FILES = " + json.dumps(list(files)) + "\nconst REVISION = '" +
                               revision.hexdigest() + "'\n" + worker, encoding="utf8")
assert set(p.name for p in OUT.iterdir()) == set(files) | {"worker.js"}, "Unexpected Pages files"
