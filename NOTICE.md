# Source and license notes

Starting with 0.1.13, Freeofy's original code, vector mark and UI drawings are licensed under the [GNU Affero General Public License, version 3 only](LICENSE) (AGPL-3.0-only). Versions through 0.1.12 remain available under GPL-3.0-or-later. Third-party components retain their respective licenses. No proprietary fonts, recordings or cover art are bundled. Android supplies the system font. The four-second AAC test tone is an original generated 440 Hz sine wave dedicated to the public domain under CC0-1.0. It is in the test APK only.

## Desktop distributions

The portable Windows and Linux archives include the Electron runtime, Chromium and its media libraries. See the [desktop notices and source links](desktop/README.md#source-and-notices), the runtime license files in each archive and the dependency licenses under `resources/app/node_modules`. The extractor and Android dependency notes below apply to the Android app.

## Android extractor

The Java library in extractor/ builds [NewPipeExtractor v0.27.1](https://github.com/TeamNewPipe/NewPipeExtractor/tree/6ce85c1af05bbb854bae73f8936fd9f75bb8f9e1) from upstream extractor and timeago-parser main sources with its original copyright notices and GPL-3.0-or-later license. The [TeamNewPipe nanojson fork](https://github.com/TeamNewPipe/nanojson/tree/e9d656ddb49a412a5a0a5d5ef20ca7ef09549996) is Apache-2.0 and is compiled alongside it. Freeofy supplies the Gradle integration and generates Java lite messages from the upstream proto files. No JitPack artifact, extracted APK, precompiled NewPipe library, Python interpreter, FFmpeg, service API key or self-updater ships in Freeofy. Run python tools/verify_sources.py to retrieve both archives and compare their digests and every vendored source byte. The script also accepts two local ZIPs in that order.

Freeofy adapts NewPipeExtractor's Utils.java at build time for older Android versions. The androidSources task in extractor/build.gradle.kts replaces the Charset overloads of URLDecoder and URLEncoder with their UTF-8 name equivalents and handles the checked exception. The same build task adds an opt-in player-only path to YoutubeStreamExtractor.java. Freeofy uses the player response thumbnails and skips the optional web metadata and watch-next requests. The pinned source files stay byte-identical to upstream. The source distribution includes this transformation.

The build pins jsoup 1.24.1 (MIT), protobuf-javalite and protoc 4.36.2 (BSD-3-Clause), Rhino and rhino-engine 1.8.1 (MPL-2.0), and JSR-305 annotations 3.0.2 (Maven POM declares Apache-2.0, confirm file-level notices). See [license texts](LICENSES). The nanojson sources carry the original copyright notice for the nanojson Authors, 2011. Inspect upstream YouTube player JavaScript handling and Rhino execution with F-Droid before release. The exact unmodified sources for these dependencies are available from the corresponding Maven Central source coordinates and the upstream projects.

## Android app dependencies

AndroidX including Compose, Material, Room, Lifecycle, DataStore and Media3, Kotlin, coroutines and OkHttp are Apache-2.0. Versions and build plugins are pinned in gradle/libs.versions.toml. The Gradle distribution and wrapper are Apache-2.0. Review the resolved release runtime graph and corresponding source and notice files for every transitive artifact before publication. In particular verify AndroidX graphics-path and DataStore shared-counter native libraries against the applicable AndroidX source releases. This inventory is preliminary.

Distribute the matching tagged source tree, version catalog, wrapper, source pins, build scripts and notices with any binary release. Include the upstream dependency source and notices required for that distribution. The [source tags](https://github.com/CryptoExplo/Freeofy/tags) identify Freeofy source for each version. See each release for the matching sources. Host-only live test files under build/ are excluded from distribution.
