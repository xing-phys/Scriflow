# Third-party notices

Scriflow's source and documentation use the [MIT License](LICENSE). The
Scriflow icon and derived branding are excluded from MIT and have a separate
[rights notice](LICENSE-ICON.md). The third-party files below retain their
upstream licenses and notices.

## Desktop calligraphy

The Home clock’s Chinese lunar dates, holidays and solar terms use a renamed
subset of [Ma Shan Zheng’s brush calligraphy](https://github.com/google/fonts/blob/1179807583d55291a13604e30b6affd988d08bb4/ofl/mashanzheng/MaShanZheng-Regular.ttf)
under the [SIL Open Font License 1.1](licenses/ma-shan-zheng-OFL.txt). To
regenerate the subset and Scriflow’s original dial and wordmark lettering, pass
the pinned font file to `python3 tools/build-desktop-lettering.py` with FontTools
installed.

## Offline Pinyin dictionary

The keyboard bundles a UTF-8, frequency-sorted conversion of the Android Open
Source Project's PinyinIME dictionary under the Apache License 2.0. It includes
all 65,105 entries and their syllable boundaries. See the
[original UTF-16 list](https://android.googlesource.com/platform/packages/inputmethods/PinyinIME/+/256dc3edea464afb7696d807791cd12ac2be3c2b/jni/data/rawdict_utf16_65105_freq.txt)
and [upstream license and notice](licenses/aosp-pinyin-NOTICE.txt). To regenerate
the asset, download the source from Gitiles with `?format=TEXT`, then pass the
downloaded file to `python3 scripts/build-pinyin-dictionary.py`.

## Offline English word completion

The English keyboard data is adapted from **FrequencyWords** by Hermit Dave,
derived from OpenSubtitles 2018. Scriflow filters to 24,000 frequent English
words and preserves their frequency order as a rank in an alphabetized,
compressed asset. The adapted data is under
[CC BY-SA 4.0](licenses/frequencywords-CC-BY-SA-4.0.txt). To regenerate it, pass the
[pinned English frequency list](https://github.com/hermitdave/FrequencyWords/blob/525f9b560de45753a5ea01069454e72e9aa541c6/content/2018/en/en_50k.txt)
to `python3 scripts/build-english-dictionary.py`.

## Offline handwriting recognition

The keyboard ships PaddlePaddle's [PP-OCRv6 small recognition model](https://huggingface.co/PaddlePaddle/PP-OCRv6_small_rec_onnx/tree/b8f84f0b80c529de40b4fbb3544b84fa7233a513)
under the [Apache License 2.0](licenses/paddleocr-Apache-2.0.txt). The original
ONNX file has SHA-256
`5435fd747c9e0efe15a96d0b378d5bd157e9492ed8fd80edf08f30d02fa24634`.
The UTF-8 alphabet preserves the model's `PostProcess.character_dict` order
from the same revision's `inference.yml`. Scriflow adds the CTC blank and
space classes when reading the alphabet.

Inference uses [ONNX Runtime Android 1.32.0](https://github.com/microsoft/onnxruntime/tree/v1.32.0).
Its [MIT license](licenses/onnxruntime-MIT.txt) and
[third-party notices](licenses/onnxruntime-ThirdPartyNotices.txt) ship with
the APK.

## Gradle Wrapper

The repository includes the Gradle Wrapper for its development build tooling:

- `gradle/wrapper/gradle-wrapper.jar`
- `gradlew`
- `gradlew.bat`

Gradle's build-tool source is licensed under **Apache License 2.0**. The wrapper
JAR includes that license at `META-INF/LICENSE`; an exact, unmodified copy is
provided as [licenses/gradle-wrapper-Apache-2.0.txt](licenses/gradle-wrapper-Apache-2.0.txt).
The launcher scripts retain their original Apache license headers and notices:
`gradlew` identifies copyright 2015–2021, the original authors; `gradlew.bat`
identifies copyright 2015, the original author or authors.
See [Gradle's license information](https://docs.gradle.org/current/userguide/licenses.html).

The checked-in JAR's SHA-256 is
`2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046`,
matching the checksum for the Gradle **8.11.1** bootstrap wrapper. This wrapper
downloads the configured Gradle **9.6.0** distribution, verified separately by
`distributionSha256Sum`. See [Gradle's checksum reference](https://gradle.org/release-checksums/).

Inspection of this JAR found Gradle wrapper, command-line parsing, and supporting
`org.gradle` classes, plus `META-INF/MANIFEST.MF` and `META-INF/LICENSE`. It has
no `NOTICE` entry or other library namespace. It is a small bootstrap tool,
rather than the full Gradle distribution; the wrapper and launch scripts are
not packaged into the Scriflow APK.

For redistribution, Apache License 2.0 section 4 requires a license copy,
preservation of applicable source notices, notices identifying modified files,
and preservation of applicable attribution from a supplied `NOTICE` file when
its conditions apply. Retain the embedded license, accompanying license copy,
and launcher headers when distributing these files. The complete terms are in
the license copy and [Apache's official license](https://www.apache.org/licenses/LICENSE-2.0).

## PDF import and export runtime

Scriflow includes [PDFBox Android 2.0.27.0](https://github.com/TomRoush/PdfBox-Android/tree/v2.0.27.0),
the Android port of Apache PDFBox, under Apache License 2.0. Its unmodified
[LICENSE](licenses/pdfbox-android-LICENSE.txt) and
[NOTICE](licenses/pdfbox-android-NOTICE.txt) are retained and packaged in the APK
assets. The license file also contains the upstream notices for included code
and bundled font resources. The app uses Android's native PDF renderer for
display and PDFBox for reading navigation metadata and appending vector ink to
the original PDF object graph.

PDFBox's runtime dependencies, Bouncy Castle **1.72** (`bcprov-jdk15to18`,
`bcpkix-jdk15to18`, and `bcutil-jdk15to18`), use the permissive
[Bouncy Castle license](licenses/bouncycastle-LICENSE.html), an MIT-style license.
The exact upstream license is retained and included in APK assets. See the
[upstream source license](https://github.com/bcgit/bc-java/blob/r1rv72/LICENSE.html).

Gradle resolves these app dependencies from Maven Central. Host PDF tests use [scripts/bootstrap-pdfbox.sh](scripts/bootstrap-pdfbox.sh), which
pins every runtime archive by SHA-256 before compilation and packaging. The
archives are downloaded to ignored `.tools/pdfbox/`; they are packaged in the
APK but are not checked into this repository. Gradle's dependency versions and
the host fixture's versions must remain synchronized.

## SVG image import runtime

Scriflow includes [AndroidSVG 1.4](https://bigbadaboom.github.io/androidsvg/)
(`com.caverock:androidsvg:1.4`) under Apache License 2.0. The unmodified
[license](licenses/androidsvg-LICENSE.txt) is retained and packaged in the APK.
The library parses and rasterizes SVG imports with internal entity expansion
disabled and no external file resolver. The offline dependency bootstrap pins
the JAR SHA-256 to `729c67ef475f19f112d01e4fc8e55b1f23841912f8e5090db27992801a04f79d`.

## Embedded AI chat interface

Scriflow adapts the session, composer, message and branch components and icons
from [DeepSeek chat-demo v0.1.4](https://github.com/deepseek-ai/chat-demo/tree/cdf9617c5f265d58e0e1805635b2c10a3d41284d).
The adapted source is in `renderer/markdown/chat`. The upstream
[MIT license](licenses/deepseek-chat-demo-MIT.txt) is packaged in the APK.
The session uses React and React DOM 18.3.1 (MIT), pinned in the Markdown
asset lockfile. License texts for their bundled dependencies are included in
`markdown-NOTICES.txt`.

## Offline Markdown runtime and fonts

The Markdown renderer is built from the pinned npm lockfile in
[`renderer/markdown`](renderer/markdown/package-lock.json). It packages:

- markdown-it 15.0.3, its Markdown extensions and markdown-it-texmath 1.0.0
  (MIT); MathJax 4.1.3, NewCM SVG data and math-font extensions (Apache-2.0).
- Mermaid 12.2.0, dom-to-svg 0.12.2, pdfmake 0.2.23 and core-js 3.51.0 (MIT);
  highlight.js 11.11.1 (BSD-3-Clause); DOMPurify 3.4.17
  (Apache-2.0 or MPL-2.0).
- Roboto font data from pdfmake (Apache-2.0), Noto Sans Mono and Noto Sans CJK
  (SIL Open Font License 1.1). Official font sources are commit-pinned and
  SHA-256 verified in [`fonts.json`](renderer/markdown/fonts.json).

The asset builder collects the runtime packages' upstream license/notice files,
including transitive dependencies and font licenses, into
`assets/markdown-NOTICES.txt` inside every APK. It retains the generated asset
SHA-256 inventory as `assets/markdown-assets.sha256.json`. Font files and npm
packages are fetched into ignored build caches, rather than checked into the
source repository. esbuild and Puppeteer are development tools and are not
packaged in the APK. See [Markdown blocks](docs/markdown-blocks.md) for the
offline compilation/display architecture.

## Offline ebook and DjVu runtime

The ebook reader bundles [foliate-js](https://github.com/johnfactotum/foliate-js)
at commit `78914aef4466eb960965702401634c2cb348e9b1`, under the MIT license,
copyright John Factotum. Its ZIP helpers include zip.js (BSD-3-Clause,
Gildas Lormeau) and fflate (MIT, Arjun Barrett). Original licence texts remain
beside the sources in `renderer/ebooks/vendor/foliate` and its `vendor` folder
and are included unchanged in the APK's `ebook-extension` assets.

[djvu-rs 0.45.0](https://github.com/matyushkin/djvu-rs) provides the scalar
WebAssembly DjVu decoder under MIT. Its original `LICENSE` and complete
`THIRD_PARTY_NOTICES` for the statically linked Rust crates are retained in
`renderer/ebooks/vendor/djvu` and included in APK assets. Only the scalar
decoder and its JavaScript binding are packaged.

Exact dependency hashes, the npm package integrity, and the foliate local
patch list are recorded in `renderer/ebooks/upstream.json`. The builder checks
those hashes before copying assets and creates the APK inventory
`ebook-assets.sha256.json`. Runtime parsing and fonts require no downloads.
Test-book samples have separately pinned provenance/checksums in
`tests/ebook-samples.json`; they are downloaded into ignored build storage and
are not distributed in the APK.

## Bundled browser engine and capture

Scriflow bundles the unmodified [Mozilla GeckoView](https://mozilla.github.io/geckoview/)
**160.0.20261104181552**, from Mozilla's Maven repository, under the
[Mozilla Public License 2.0](licenses/geckoview-MPL-2.0.txt). The native engine's
upstream [component license inventory](licenses/geckoview-third-party.html)
is copied unchanged from its `omni.ja`. Both files and the pinned
[source/artifact details](licenses/geckoview-SOURCE.txt) are included in APK
assets. The exact complete engine source is available at
[revision d84e7a6936554efe26097d9d9b24a0e11330e630](https://hg.mozilla.org/releases/mozilla-release/rev/d84e7a6936554efe26097d9d9b24a0e11330e630).
No Mozilla engine source files are modified by Scriflow. The application's MIT
license does not replace the engine or its components' upstream licenses.

The browser's isolated capture extension is original MIT-licensed application
code in `renderer/browser`. It uses PostCSS **8.5.33**, postcss-value-parser
**4.2.0** and their MIT-licensed runtime dependencies. Versions are locked in
`renderer/browser/package-lock.json`; the builder collects each runtime
license into `assets/browser-NOTICES.txt` and inventories every generated
asset in `assets/browser-assets.sha256.json`. esbuild is a development tool.
The application also uses the engine's Kotlin and AndroidX dependencies under
their upstream Apache-2.0 licenses.

## Downloaded development tools

Host AI tests use checksum-pinned [JSON-java 20240303](https://github.com/stleary/JSON-java)
in ignored `.tools/ai-tests`. Its upstream license applies to that development
dependency. Android uses the platform's `org.json`; the test JAR is not packaged
in the APK.

The full Gradle distribution, Android SDK/build tools, JDK, plugin dependencies,
and their caches are downloaded separately into ignored local directories.
Those build tools are not checked into this repository or included in the app
by the build scripts. Their accompanying licenses and notices remain with those tools.

In particular, the full Gradle 8.11.1 distribution carries a `NOTICE` describing
included Apache Software Foundation software and other components including
Groovy, SLF4J, JUnit, JCIFS, and HttpClient. Those components are absent from the
checked-in wrapper JAR. Do not describe the wrapper's license inventory as the
inventory for a redistributed full toolchain; preserve and review the toolchain's
own license/notice files if distributing it separately.
