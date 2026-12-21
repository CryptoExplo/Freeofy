"""Pinned scripts shared with the installable iOS player."""
# SPDX-License-Identifier: AGPL-3.0-only
from pathlib import Path

HERE = Path(__file__).resolve().parent
MODULES = HERE / "node_modules"


def shared_files():
    yield "phone-link.js", HERE / "phone-link.js"
    yield "peerjs.min.js", MODULES / "peerjs/dist/peerjs.min.js"
    for name in ["peerjs", "peerjs-js-binarypack", "eventemitter3", "webrtc-adapter", "sdp", "@msgpack/msgpack"]:
        notice = next((MODULES / name).glob("LICENSE*"))
        yield name.replace("/", "-") + "-LICENSE.txt", notice
