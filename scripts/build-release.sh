#!/usr/bin/env bash
# Prepare a verified, versioned release APK locally. This does not publish it.
set -euo pipefail
ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
apk_abi=universal
if [[ "${1:-}" == --arm64 ]]; then
  apk_abi=arm64-v8a
  shift
fi
# Accept a complete old signing environment when no current variable is set.
# An explicitly empty current variable still requests current configuration.
current_signing=false
for field in KEYSTORE KEY_ALIAS STORE_PASSWORD KEY_PASSWORD; do
  variable="SCRIFLOW_$field"
  if [[ -v "$variable" ]]; then current_signing=true; fi
done
if [[ "$current_signing" == false ]]; then
  for field in KEYSTORE KEY_ALIAS STORE_PASSWORD KEY_PASSWORD; do
    variable="SCRIFLOW_$field"
    legacy="SCRIBBLOW_$field"
    if [[ -v "$legacy" ]]; then export "$variable=${!legacy}"; fi
  done
fi
for variable in SCRIFLOW_KEYSTORE SCRIFLOW_KEY_ALIAS SCRIFLOW_STORE_PASSWORD SCRIFLOW_KEY_PASSWORD; do
  [[ -n "${!variable:-}" ]] || {
    printf 'Missing %s. See docs/releasing.md.\n' "$variable" >&2; exit 1;
  }
done
[[ -f "$SCRIFLOW_KEYSTORE" ]] || { echo 'The release keystore file does not exist.' >&2; exit 1; }
if [[ -z "${JAVA_HOME:-}" && -x .tools/jdk-17.0.21+9/bin/java ]]; then
  export JAVA_HOME="$ROOT/.tools/jdk-17.0.21+9"
fi
python3 scripts/browser_engine.py check
./gradlew --no-daemon "$@" "-PscriflowReleaseAbi=$apk_abi" :app:lintRelease :app:assembleRelease
python3 scripts/browser_engine.py verify
python3 - "$apk_abi" <<'PY'
from pathlib import Path
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile

version = dict(line.split('=', 1) for line in Path('app/version.properties').read_text().splitlines()
               if '=' in line)['versionName']
if not re.fullmatch(r'(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)(?:-(?:alpha|beta|rc)\.[1-9][0-9]*)?', version):
    raise SystemExit('Use MAJOR.MINOR.PATCH with optional -alpha.N, -beta.N, or -rc.N. See docs/releasing.md.')
output_dir = os.environ.get('SCRIFLOW_RELEASE_OUTPUT_DIR')
if output_dir is not None and not output_dir.strip():
    raise SystemExit('SCRIFLOW_RELEASE_OUTPUT_DIR must not be empty.')
directory = Path(output_dir or 'build/releases')
directory.mkdir(parents=True, exist_ok=True)
abi = sys.argv[1]
suffix = '' if abi == 'universal' else '-' + abi
destination = directory / f'scriflow-{version}{suffix}.apk'
fd, temporary = tempfile.mkstemp(prefix='.release-', dir=directory)
os.close(fd)
try:
    shutil.copyfile('app/build/outputs/apk/release/app-release.apk', temporary)
    # Verify the staged bytes, even if another Gradle build replaces its output.
    keytool = str(Path(os.environ['JAVA_HOME']) / 'bin/keytool') if os.environ.get('JAVA_HOME') else 'keytool'
    certificate = subprocess.run([
        keytool, '-exportcert', '-keystore', os.environ['SCRIFLOW_KEYSTORE'],
        '-alias', os.environ['SCRIFLOW_KEY_ALIAS'],
        '-storepass:env', 'SCRIFLOW_STORE_PASSWORD',
    ], capture_output=True, check=False)
    if certificate.returncode:
        raise SystemExit('Cannot read the configured signing certificate; no release was staged.')
    expected = hashlib.sha256(certificate.stdout).hexdigest()
    pinned = Path('release-signing-certificate.sha256')
    if pinned.is_file() and pinned.read_text().strip().lower() != expected:
        raise SystemExit('Configured key does not match the permanent release certificate; no release was staged.')
    subprocess.run([
        'python3', 'scripts/verify-apk.py', temporary, '--variant', 'release',
        '--abi', abi, '--signature', 'signed', '--certificate-sha256', expected,
    ], check=True)
    digest = hashlib.sha256(Path(temporary).read_bytes()).hexdigest()
    os.replace(temporary, destination)
finally:
    if os.path.exists(temporary): os.unlink(temporary)
checksum = destination.with_suffix('.apk.sha256')
checksum.write_text(digest + '  ' + destination.name + '\n')
print('Prepared: ' + str(destination.resolve()))
print('Checksum: ' + str(checksum.resolve()))
PY
