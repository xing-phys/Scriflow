#!/usr/bin/env bash
# Exercise AI and alphaXiv transports, credentials and history with the same host-side org.json dependency.
set -euo pipefail
ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
CACHE="$ROOT/.tools/ai-tests"
JSON="$CACHE/json-20240303.jar"
SHA=3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed
mkdir -p "$CACHE" build/ai-tests
if [[ ! -f "$JSON" ]] || ! printf '%s  %s\n' "$SHA" "$JSON" | sha256sum --check --status; then
  curl -fsSL https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar -o "$JSON.tmp"
  printf '%s  %s\n' "$SHA" "$JSON.tmp" | sha256sum --check --status
  mv "$JSON.tmp" "$JSON"
fi
javac -encoding UTF-8 -source 8 -target 8 -cp "$JSON" -d build/ai-tests \
  tests/ai-support/android/content/Context.java tests/ai-support/android/content/SharedPreferences.java \
  tests/ai-support/android/security/keystore/KeyProperties.java tests/ai-support/android/security/keystore/KeyGenParameterSpec.java \
  tests/ai-support/android/util/Base64.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiConfig.java \
  app/src/main/java/org/eink/inkprobe/notebook/ChatGpt*.java tests/ChatGptTest.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookCredentials.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAlphaXiv.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAlphaXivStore.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAlphaXivResults.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAlphaXivClient.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookPdfCopy.java tests/NotebookAlphaXivTest.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiSettings.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiModel.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiModelLibrary.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiAttachment.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiConversation.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiHistory.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiContext.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiUsage.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiClient.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiSession.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiTools.java \
  app/src/main/java/org/eink/inkprobe/notebook/NotebookAiSearch.java tests/NotebookAiUnifiedTest.java \
  tests/NotebookAiTest.java tests/NotebookAiContextTest.java tests/NotebookAiHistoryTest.java tests/NotebookAiModelsTest.java tests/NotebookAiSettingsTest.java tests/NotebookAiStreamingTest.java
java -ea -cp "build/ai-tests:$JSON" org.eink.inkprobe.notebook.NotebookAiTest
java -ea -cp "build/ai-tests:$JSON" org.eink.inkprobe.notebook.NotebookAiContextTest
java -ea -cp "build/ai-tests:$JSON" org.eink.inkprobe.notebook.NotebookAiHistoryTest
java -ea -cp "build/ai-tests:$JSON" org.eink.inkprobe.notebook.NotebookAiModelsTest
java -ea -cp "build/ai-tests:$JSON" org.eink.inkprobe.notebook.NotebookAiSettingsTest
java -ea -cp "build/ai-tests:$JSON" org.eink.inkprobe.notebook.ChatGptTest
java -ea -cp "build/ai-tests:$JSON" org.eink.inkprobe.notebook.NotebookAiStreamingTest
java -ea -cp "build/ai-tests:$JSON" org.eink.inkprobe.notebook.NotebookAiUnifiedTest
java -ea -cp "build/ai-tests:$JSON" org.eink.inkprobe.notebook.NotebookAlphaXivTest
