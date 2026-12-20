#!/usr/bin/env python3
"""Inspect the packaged app before installation or distribution.

Requires Android SDK Build Tools (aapt and apksigner), but no signing key.
Examples:
  python3 scripts/verify-apk.py app/build/outputs/apk/release/app-release-unsigned.apk --signature unsigned
  python3 scripts/verify-apk.py build/scriflow-debug.apk --variant debug
  python3 scripts/verify-apk.py release.apk --certificate-sha256 EXPECTED_HEX_DIGEST
"""

import argparse
from dataclasses import dataclass, field
import json
import hashlib
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parent.parent
PACKAGE = 'org.eink.inkprobe'
LAUNCHER = PACKAGE + '.notebook.NotebookLibraryActivity'
HOME = PACKAGE + '.notebook.NotebookDesktopActivity'
SLEEP_SERVICE = PACKAGE + '.notebook.NotebookSleepService'
FLOATING_SERVICE = PACKAGE + '.notebook.NotebookDesktopFloatingService'
PDF_IMPORT = PACKAGE + '.notebook.NotebookPdfImportActivity'
EBOOK_IMPORT = PACKAGE + '.notebook.NotebookEbookImportActivity'
NOTEBOOK_SCREENS = {PACKAGE + '.notebook.' + name for name in (
    'NotebookLibraryActivity', 'NotebookDesktopActivity', 'NotebookActivity', 'NotebookAiActivity', 'NotebookSettingsActivity',
    'NotebookBrowserActivity', 'NotebookWebsitesActivity', 'NotebookBrowserBookmarksActivity', 'NotebookAlphaXivActivity',
    'NotebookBrowserHistoryActivity', 'NotebookBrowserDataActivity', 'NotebookFilesActivity',
    'NotebookEbookActivity', 'NotebookEbookLibraryActivity', 'NotebookEbookImportActivity',
    'NotebookPdfExportActivity', 'NotebookPdfImportActivity', 'NotebookShareActivity')}
DIAGNOSTICS = {PACKAGE + '.MainActivity', PACKAGE + '.notebook.NotebookSelfTestActivity',
               PACKAGE + '.notebook.NotebookBrowserSelfTestActivity', PACKAGE + '.notebook.NotebookBrowserDataSelfTestActivity',
               PACKAGE + '.notebook.NotebookBrowserOverlaySelfTestActivity', PACKAGE + '.notebook.NotebookEbookSelfTestActivity',
               PACKAGE + '.notebook.NotebookReadingSelfTestActivity', PACKAGE + '.notebook.NotebookReadingFixtureActivity'}
# Gecko's standard runtime permissions support media/audio and its process services.
# Microphone and Android-10 storage access are requested at runtime. The file
# manager uses the special All files access setting on newer Android versions.
PERMISSIONS = {'android.permission.ACCESS_NETWORK_STATE', 'android.permission.ACCESS_WIFI_STATE',
               'android.permission.EXPAND_STATUS_BAR', 'android.permission.INTERNET',
               'android.permission.FOREGROUND_SERVICE', 'android.permission.FOREGROUND_SERVICE_DATA_SYNC', 'android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION',
               'android.permission.RECORD_AUDIO', 'android.permission.REQUEST_INSTALL_PACKAGES',
               'android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS',
               'android.permission.READ_EXTERNAL_STORAGE', 'android.permission.WRITE_EXTERNAL_STORAGE',
               'android.permission.MANAGE_EXTERNAL_STORAGE',
               'android.permission.WAKE_LOCK', 'android.permission.MODIFY_AUDIO_SETTINGS',
               PACKAGE + '.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'}
COMPONENTS = {'activity', 'activity-alias', 'service', 'receiver', 'provider'}


class VerificationError(Exception):
    pass


@dataclass
class Element:
    tag: str
    attributes: dict = field(default_factory=dict)
    children: list = field(default_factory=list)

    def walk(self):
        yield self
        for child in self.children:
            yield from child.walk()


def require(condition, message):
    if not condition:
        raise VerificationError(message)


def sdk_from_local_properties():
    properties = ROOT / 'local.properties'
    if not properties.is_file():
        return None
    # java.util.Properties uses ISO-8859-1 and backslash escapes. In particular,
    # Android Studio escapes spaces, colons, backslashes, and non-ASCII paths.
    logical_lines, pending = [], ''
    for line in properties.read_text(encoding='iso-8859-1').splitlines():
        line = pending + (line.lstrip(' \t\f') if pending else line)
        trailing_slashes = len(line) - len(line.rstrip('\\'))
        if trailing_slashes % 2:
            pending = line[:-1]
        else:
            logical_lines.append(line)
            pending = ''
    if pending:
        logical_lines.append(pending)
    sdk = None
    for line in logical_lines:
        match = re.match(r'^\s*sdk\.dir(?:\s*[:=]\s*|\s+)(.*)$', line)
        if not match:
            continue
        value, decoded, index = match.group(1), [], 0
        while index < len(value):
            character = value[index]
            index += 1
            if character == '\\' and index < len(value):
                character = value[index]
                index += 1
                if character == 'u':
                    digits = value[index:index + 4]
                    require(re.fullmatch(r'[0-9a-fA-F]{4}', digits), 'Invalid Unicode escape in local.properties sdk.dir.')
                    character = chr(int(digits, 16))
                    index += 4
                else:
                    character = {'t': '\t', 'n': '\n', 'r': '\r', 'f': '\f'}.get(character, character)
            decoded.append(character)
        sdk = ''.join(decoded)
    return (ROOT / sdk) if sdk else None


def find_tool(name, explicit):
    if explicit:
        return explicit
    candidates = []
    configured_sdk = sdk_from_local_properties()
    if configured_sdk:
        candidates.append(configured_sdk / 'build-tools/36.0.0' / name)
    for variable in ('ANDROID_HOME', 'ANDROID_SDK_ROOT'):
        if os.environ.get(variable):
            candidates.append(Path(os.environ[variable]) / 'build-tools/36.0.0' / name)
    candidates += [ROOT / '.tools/android-sdk/build-tools/36.0.0' / name,
                   ROOT / '.tools/android-sdk/build-tools/35.0.0' / name,
                   ROOT / '.tools/sdk-build35/android-15' / name,
                   ROOT / '.tools/build-tools-30.0.3' / name]
    for candidate in candidates:
        if candidate.is_file() and os.access(candidate, os.X_OK):
            return str(candidate)
    executable = shutil.which(name)
    require(executable, f'Cannot find {name}; pass --{name} or install Android SDK Build Tools.')
    return executable


def run(command, success=True):
    try:
        result = subprocess.run(command, text=True, capture_output=True, check=False)
    except OSError as error:
        raise VerificationError(f'Cannot run {command[0]}: {error}') from error
    if success and result.returncode:
        raise VerificationError(f'{Path(command[0]).name} failed:\n{result.stderr.strip() or result.stdout.strip()}')
    return result


def decode_attribute(value):
    # aapt prints strings as a quoted value followed by an optional (Raw: ...) value.
    match = re.match(r'"(?:\\.|[^"\\])*"', value)
    if match:
        try:
            return json.loads(match.group())
        except json.JSONDecodeError as error:
            raise VerificationError('Unsupported quoted manifest attribute: ' + value) from error
    match = re.fullmatch(r'\(type 0x[0-9a-fA-F]+\)(0x[0-9a-fA-F]+)', value)
    if match:
        return int(match.group(1), 16)
    return value


def parse_manifest(tree, root_tag='manifest'):
    """Reconstruct aapt xmltree's indentation hierarchy, including typed booleans."""
    roots, stack = [], []
    for line in tree.splitlines():
        match = re.match(r'^(\s*)E: ([^\s(]+)(?:\s.*)?$', line)
        if match:
            indent = len(match.group(1))
            element = Element(match.group(2))
            while stack and stack[-1][0] >= indent:
                stack.pop()
            (stack[-1][1].children if stack else roots).append(element)
            stack.append((indent, element))
            continue
        match = re.match(r'^\s*A: ([^=(]+)(?:\(0x[0-9a-fA-F]+\))?=(.*)$', line)
        if match:
            require(stack, 'Manifest attribute appeared without an element.')
            key = match.group(1)
            require(key not in stack[-1][1].attributes, f'Duplicate manifest attribute: {key}')
            stack[-1][1].attributes[key] = decode_attribute(match.group(2))
    require(len(roots) == 1 and roots[0].tag == root_tag, f'Cannot read APK {root_tag}.')
    return roots[0]


def verify_sleep_service(aapt, apk, manifest):
    # Release resource optimization shortens XML paths. Follow the actual resource
    # referenced by the service instead of assuming the filename in the source tree.
    service = next(item for item in manifest.walk() if item.tag == 'service' and component_name(item) == SLEEP_SERVICE)
    resource = next(child.attributes['android:resource'] for child in service.children
                    if child.tag == 'meta-data' and child.attributes.get('android:name') == 'android.accessibilityservice')
    dump = run([aapt, 'dump', '--values', 'resources', str(apk)]).stdout
    paths = re.findall(r'(?m)^ +resource ' + re.escape(resource.lstrip('@')) +
                       r' [^ ]+:xml/sleep_clock: .*\n +\(string(?:8|16)?\) "([^"]+)"', dump)
    require(len(paths) == 1, 'Missing unique sleep clock accessibility configuration.')
    tree = run([aapt, 'dump', 'xmltree', str(apk), paths[0]]).stdout
    config = parse_manifest(tree, 'accessibility-service')
    require(not config.children and set(config.attributes) == {
            'android:description', 'android:accessibilityFeedbackType', 'android:canRetrieveWindowContent'}
            and config.attributes['android:canRetrieveWindowContent'] == 0,
            'The sleep clock must not request window access, events or additional capabilities.')


def read_version(path):
    require(path.is_file(), f'Missing version properties: {path}')
    properties = {}
    for line in path.read_text(encoding='utf-8').splitlines():
        line = line.strip()
        if line and not line.startswith(('#', '!')) and '=' in line:
            key, value = line.split('=', 1)
            properties[key.strip()] = value.strip()
    require(properties.get('versionName') and properties.get('versionCode', '').isdigit(),
            f'Invalid versionName/versionCode in {path}')
    return properties['versionName'], int(properties['versionCode'])


def component_name(element):
    name = element.attributes.get('android:name', '')
    if name.startswith('.'):
        return PACKAGE + name
    return PACKAGE + '.' + name if name and '.' not in name else name


def main_activity_filter(component, *required_categories):
    for intent in component.children:
        if intent.tag != 'intent-filter':
            continue
        actions = {child.attributes.get('android:name') for child in intent.children if child.tag == 'action'}
        categories = {child.attributes.get('android:name') for child in intent.children if child.tag == 'category'}
        if 'android.intent.action.MAIN' in actions and categories.issuperset(required_categories):
            return True
    return False


def verify_manifest(manifest, badging, variant, version):
    name, code = version
    require(manifest.attributes.get('package') == PACKAGE, f'Expected application ID {PACKAGE}.')
    require(manifest.attributes.get('android:versionName') == name, f'Expected versionName {name}.')
    require(manifest.attributes.get('android:versionCode') == code, f'Expected versionCode {code}.')
    applications = [child for child in manifest.children if child.tag == 'application']
    require(len(applications) == 1, 'Expected one application declaration.')
    application = applications[0]
    require(bool(application.attributes.get('android:debuggable', 0)) == (variant == 'debug'),
            f'Expected debuggable={str(variant == "debug").lower()} for {variant}.')
    require(application.attributes.get('android:allowBackup') == 0, 'Automatic Android backup must remain disabled.')
    require(bool(application.attributes.get('android:requestLegacyExternalStorage', 0)),
            'Android 10 file management requires legacy shared storage access.')
    require(application.attributes.get('android:usesCleartextTraffic') == 0, 'AI credentials must use HTTPS; cleartext traffic must be disabled.')
    require('android:icon' in application.attributes, 'Missing launcher icon.')
    labels = re.findall(r"^application-label(?:-[^:]+)?:'([^']*)'$", badging, re.MULTILINE)
    require(labels and set(labels) == {'Scriflow'}, 'Expected the Scriflow label in every packaged locale.')
    sdk = [child for child in manifest.children if child.tag == 'uses-sdk']
    require(len(sdk) == 1 and sdk[0].attributes.get('android:minSdkVersion') == 29
            and sdk[0].attributes.get('android:targetSdkVersion') == 29, 'Expected minSdk=29 and targetSdk=29.')
    permissions = {element.attributes.get('android:name') for element in manifest.walk()
                   if element.tag.startswith('uses-permission')}
    require(permissions == PERMISSIONS, f'Unexpected permissions: {sorted(permissions, key=str)}; expected {sorted(PERMISSIONS)}.')
    for element in manifest.walk():
        if element.tag == 'uses-permission' and element.attributes.get('android:name') == 'android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS':
            require(element.attributes.get('android:maxSdkVersion') == 29,
                    'Only the Android 10 MatePad sleep clock may request a battery exception.')
        if element.tag == 'uses-permission' and element.attributes.get('android:name') in {
                'android.permission.READ_EXTERNAL_STORAGE', 'android.permission.WRITE_EXTERNAL_STORAGE'}:
            require(element.attributes.get('android:maxSdkVersion') == 29,
                    'Legacy file permissions must apply only to Android 10; newer systems use All files access.')
    microphones = [child for child in manifest.children if child.tag == 'uses-feature'
                   and child.attributes.get('android:name') == 'android.hardware.microphone']
    require(len(microphones) == 1 and microphones[0].attributes.get('android:required') == 0,
            'Microphone hardware must be optional so tablets without it remain supported.')
    components = [child for child in application.children if child.tag in COMPONENTS]
    names = [component_name(component) for component in components]
    require(all(names) and len(names) == len(set(names)), 'Missing or duplicate component names.')
    require(NOTEBOOK_SCREENS <= set(names), 'Missing a production notebook screen.')
    cast_service = next((item for item in components if component_name(item) == PACKAGE + '.notebook.NotebookCastService'), None)
    require(cast_service is not None and cast_service.tag == 'service'
            and cast_service.attributes.get('android:exported') == 0
            and cast_service.attributes.get('android:process') in {':cast', PACKAGE + ':cast'}
            and cast_service.attributes.get('android:foregroundServiceType') == 32,
            'Screen capture requires an unexported mediaProjection foreground service.')
    download_service = next((item for item in components if component_name(item) == PACKAGE + '.notebook.NotebookDownloadService'), None)
    require(download_service is not None and download_service.tag == 'service'
            and download_service.attributes.get('android:exported') == 0
            and download_service.attributes.get('android:foregroundServiceType') == 1,
            'Downloads require an unexported dataSync foreground service.')
    for service_name in (FLOATING_SERVICE, SLEEP_SERVICE):
        service = next((item for item in components if component_name(item) == service_name), None)
        require(service is not None and service.tag == 'service'
                and bool(service.attributes.get('android:exported'))
                and service.attributes.get('android:permission') == 'android.permission.BIND_ACCESSIBILITY_SERVICE'
                and {element.attributes.get('android:name') for element in service.walk() if element.tag == 'action'}
                    == {'android.accessibilityservice.AccessibilityService'}
                and any(element.tag == 'meta-data' and element.attributes.get('android:name') == 'android.accessibilityservice'
                        and 'android:resource' in element.attributes for element in service.children),
                f'{service_name} must be bindable only by Android Accessibility.')
    update_service = next((item for item in components if component_name(item) == PACKAGE + '.notebook.NotebookUpdateService'), None)
    require(update_service is not None and update_service.tag == 'service'
            and update_service.attributes.get('android:exported') == 0
            and update_service.attributes.get('android:foregroundServiceType') == 1,
            'Updates require an unexported dataSync foreground service.')
    update_provider = next((item for item in components if component_name(item) == PACKAGE + '.notebook.NotebookUpdateProvider'), None)
    require(update_provider is not None and update_provider.tag == 'provider'
            and update_provider.attributes.get('android:exported') == 0
            and bool(update_provider.attributes.get('android:grantUriPermissions'))
            and update_provider.attributes.get('android:authorities') == PACKAGE + '.updates',
            'Update installers require an unexported provider with individual read grants.')
    cleanup_receiver = next((item for item in components if component_name(item) == PACKAGE + '.notebook.NotebookUpdateCleanupReceiver'), None)
    require(cleanup_receiver is not None and cleanup_receiver.tag == 'receiver'
            and cleanup_receiver.attributes.get('android:exported') == 0,
            'Update cleanup must use a private package-replacement receiver.')
    cast_screen = next((item for item in components if component_name(item) == PACKAGE + '.notebook.NotebookCastActivity'), None)
    require(cast_screen is not None and cast_screen.tag == 'activity' and cast_screen.attributes.get('android:exported') == 0,
            'Casting controls must be private to the app.')
    share_screen = next((item for item in components if component_name(item) == PACKAGE + '.notebook.NotebookShareActivity'), None)
    share_service = next((item for item in components if component_name(item) == PACKAGE + '.notebook.NotebookShareService'), None)
    require(share_screen is not None and share_screen.tag == 'activity' and share_screen.attributes.get('android:exported') == 0
            and share_service is not None and share_service.tag == 'service' and share_service.attributes.get('android:exported') == 0
            and share_service.attributes.get('android:foregroundServiceType') == 1
            and bool(share_service.attributes.get('android:stopWithTask')),
            'Wi-Fi Sharing requires a private panel and dataSync service that stops with the app task.')
    file_provider = next((item for item in components if component_name(item) == PACKAGE + '.notebook.NotebookFileProvider'), None)
    require(file_provider is not None and file_provider.tag == 'provider'
            and file_provider.attributes.get('android:exported') == 0
            and bool(file_provider.attributes.get('android:grantUriPermissions'))
            and file_provider.attributes.get('android:authorities') == PACKAGE + '.tabletfiles',
            'Shared files must use an unexported provider with individual URI grants.')
    transfer_provider = next((item for item in components if component_name(item) == PACKAGE + '.notebook.NotebookTransferProvider'), None)
    require(transfer_provider is not None and transfer_provider.tag == 'provider'
            and transfer_provider.attributes.get('android:exported') == 0
            and not transfer_provider.attributes.get('android:grantUriPermissions', 0)
            and transfer_provider.attributes.get('android:authorities') == PACKAGE + '.transfers',
            'In-app transfer URIs must remain private and cannot be granted to other apps.')
    for component in components:
        if component_name(component) in NOTEBOOK_SCREENS:
            # ActivityInfo.SCREEN_ORIENTATION_BEHIND is 3: preserve direction while launching.
            require(component.attributes.get('android:screenOrientation') == 3,
                    'Notebook screens must inherit orientation before the shared controller starts.')
    launchers = [component_name(component) for component in components
                 if main_activity_filter(component, 'android.intent.category.LAUNCHER')]
    require(launchers == [LAUNCHER], f'Expected only the notebook library launcher; found {launchers}.')
    launcher = next(component for component in components if component_name(component) == LAUNCHER)
    require(bool(launcher.attributes.get('android:exported', 0)), 'Launcher must be explicitly exported.')
    homes = [component for component in components if main_activity_filter(component, 'android.intent.category.HOME')]
    require(len(homes) == 1 and component_name(homes[0]) == HOME, 'Expected a dedicated Scriflow Home activity.')
    desktop = homes[0]
    require(desktop.tag == 'activity' and bool(desktop.attributes.get('android:exported', 0))
            and desktop.attributes.get('android:launchMode') == 2  # singleTask
            and desktop.attributes.get('android:taskAffinity') == PACKAGE + '.desktop'
            and bool(desktop.attributes.get('android:excludeFromRecents', 0))
            and main_activity_filter(desktop, 'android.intent.category.HOME', 'android.intent.category.DEFAULT'),
            'The Home activity must be exported and run in its own Home task.')
    if variant == 'debug':
        require(DIAGNOSTICS <= set(names), 'Debug APK is missing diagnostic activity declarations.')
    if variant == 'release':
        require(not application.attributes.get('android:testOnly', 0), 'Release APK must not be marked testOnly.')
        require(not (DIAGNOSTICS & set(names)), 'Release APK still declares a diagnostic activity.')
        exported = set()
        for component in components:
            default_exported = component.tag != 'provider' and any(
                child.tag == 'intent-filter' for child in component.children)
            if bool(component.attributes.get('android:exported', default_exported)):
                exported.add(component_name(component))
        require(exported == {LAUNCHER, HOME, PDF_IMPORT, EBOOK_IMPORT, FLOATING_SERVICE, SLEEP_SERVICE},
                f'Release APK exports unexpected components: {sorted(exported)}.')
    ebook_import = next(component for component in components if component_name(component) == EBOOK_IMPORT)
    ebook_types = {'application/epub+zip', 'application/x-mobipocket-ebook', 'application/vnd.amazon.ebook',
                   'application/x-fictionbook+xml', 'image/vnd.djvu', 'image/x-djvu',
                   'application/vnd.comicbook+zip', 'application/x-cbz', 'text/plain', 'text/html'}
    ebook_filters = [child for child in ebook_import.children if child.tag == 'intent-filter']
    require(len(ebook_filters) == 2, 'Expected ebook Open with and Share filters.')
    for intent in ebook_filters:
        actions = {child.attributes.get('android:name') for child in intent.children if child.tag == 'action'}
        types = {child.attributes['android:mimeType'] for child in intent.children if child.tag == 'data' and 'android:mimeType' in child.attributes}
        schemes = {child.attributes['android:scheme'] for child in intent.children if child.tag == 'data' and 'android:scheme' in child.attributes}
        require(types == ebook_types and (actions == {'android.intent.action.VIEW'} and schemes == {'content', 'file'}
                or actions == {'android.intent.action.SEND'} and not schemes), 'Unexpected ebook opening types or URI schemes.')
    require(not any(component_name(item) == PACKAGE + '.notebook.NotebookEbookSnapshotProvider'
                    or item.attributes.get('android:authorities') == PACKAGE + '.ebookviews' for item in components),
            'The retired ebook snapshot provider must stay out of the APK.')
    pdf_import = next(component for component in components if component_name(component) == PDF_IMPORT)
    pdf_filters = [child for child in pdf_import.children if child.tag == 'intent-filter']
    require(len(pdf_filters) == 2, 'Expected PDF Open with and Share filters.')
    require({child.attributes.get('android:name') for intent in pdf_filters
             for child in intent.children if child.tag == 'action'}
            == {'android.intent.action.VIEW', 'android.intent.action.SEND'}, 'Missing PDF Open with or Share action.')
    for intent in pdf_filters:
        actions = {child.attributes.get('android:name') for child in intent.children if child.tag == 'action'}
        categories = {child.attributes.get('android:name') for child in intent.children if child.tag == 'category'}
        types = {child.attributes['android:mimeType'] for child in intent.children
                 if child.tag == 'data' and 'android:mimeType' in child.attributes}
        schemes = {child.attributes['android:scheme'] for child in intent.children
                   if child.tag == 'data' and 'android:scheme' in child.attributes}
        require(types == {'application/pdf'} and categories == {'android.intent.category.DEFAULT'},
                'External PDF entry point must match only PDF documents.')
        require(actions == {'android.intent.action.VIEW'} and schemes == {'content', 'file'}
                or actions == {'android.intent.action.SEND'} and not schemes,
                'Unexpected external PDF action or URI scheme.')


def contains_signing_block(apk):
    # The APK Signing Block's footer is immediately before the ZIP central directory.
    with apk.open('rb') as package:
        package.seek(0, os.SEEK_END)
        size = package.tell()
        tail_size = min(size, 65557)  # EOCD + largest possible ZIP comment.
        package.seek(size - tail_size)
        tail = package.read()
        marker = tail.rfind(b'PK\x05\x06')
        require(marker >= 0 and marker + 22 <= len(tail), 'Missing APK ZIP end-of-directory record.')
        comment_size = struct.unpack_from('<H', tail, marker + 20)[0]
        require(marker + 22 + comment_size == len(tail), 'Invalid APK ZIP directory or trailing data.')
        offset = struct.unpack_from('<I', tail, marker + 16)[0]
        require(offset != 0xffffffff, 'ZIP64 APKs are not supported by this verification helper.')
        if offset < 24:
            return False
        package.seek(offset - 16)
        return package.read(16) == b'APK Sig Block 42'


def verify_signature(apk, apksigner, signature, expected_digest):
    result = run([apksigner, 'verify', '--verbose', '--print-certs', str(apk)], success=False)
    if signature == 'signed':
        require(result.returncode == 0, 'APK signature does not verify:\n' + (result.stderr.strip() or result.stdout.strip()))
        digests = re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)$', result.stdout, re.MULTILINE)
        require(digests, 'apksigner did not report a signer certificate.')
        if expected_digest:
            expected = re.sub(r'[:\s]', '', expected_digest).lower()
            require(re.fullmatch('[0-9a-f]{64}', expected), 'Expected certificate SHA-256 must contain 64 hexadecimal digits.')
            require({digest.lower() for digest in digests} == {expected}, 'Signing certificate does not match the expected SHA-256 digest.')
        return ', '.join(digests)
    require(not expected_digest, '--certificate-sha256 requires --signature signed.')
    require(result.returncode != 0, 'Expected an unsigned APK, but its signature verifies.')
    with zipfile.ZipFile(apk) as package:
        jar_signatures = [name for name in package.namelist() if re.fullmatch(
            r'META-INF/[^/]+\.(SF|RSA|DSA|EC)', name, flags=re.IGNORECASE)]
    require(not jar_signatures and not contains_signing_block(apk), 'Expected unsigned APK still contains signing data.')
    return None


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('apk', type=Path)
    parser.add_argument('--variant', choices=('debug', 'release'), default='release')
    parser.add_argument('--abi', choices=('universal', 'arm64-v8a'),
                        help='Expected release ABI coverage (default: ARM64).')
    parser.add_argument('--signature', choices=('signed', 'unsigned'), default='signed')
    parser.add_argument('--aapt', help='Path to Android SDK Build Tools aapt.')
    parser.add_argument('--apksigner', help='Path to Android SDK Build Tools apksigner.')
    parser.add_argument('--version-properties', type=Path, default=ROOT / 'app/version.properties')
    parser.add_argument('--certificate-sha256', help='Expected release signer certificate SHA-256 (optional).')
    args = parser.parse_args()
    if args.variant == 'debug' and args.abi is not None:
        parser.error('--abi requires --variant release')
    required_abis = {'arm64-v8a'}
    if args.variant == 'debug' or args.abi == 'universal':
        required_abis.add('armeabi-v7a')
    try:
        require(args.apk.is_file(), f'APK not found: {args.apk}')
        aapt = find_tool('aapt', args.aapt)
        apksigner = find_tool('apksigner', args.apksigner)
        version = read_version(args.version_properties)
        badging = run([aapt, 'dump', 'badging', str(args.apk)]).stdout
        manifest = parse_manifest(run([aapt, 'dump', 'xmltree', str(args.apk), 'AndroidManifest.xml']).stdout)
        verify_manifest(manifest, badging, args.variant, version)
        verify_sleep_service(aapt, args.apk, manifest)
        with zipfile.ZipFile(args.apk) as package:
            if args.variant == 'release':
                packaged_abis = {name.split('/')[1] for name in package.namelist() if name.startswith('lib/')}
                require(packaged_abis == required_abis,
                        f'Expected release ABIs {sorted(required_abis)}, found {sorted(packaged_abis)}.')
            require('assets/LICENSE' in package.namelist(), 'APK is missing its MIT license notice.')
            for name in ('index.html', 'viewer.js', 'viewer.css'):
                require(package.read('assets/cast/' + name) == (ROOT / 'app/src/main/assets/cast' / name).read_bytes(),
                        'APK cast viewer differs from its source: ' + name)
            for name in ('index.html', 'share.js', 'share.css'):
                require(package.read('assets/share/' + name) == (ROOT / 'app/src/main/assets/share' / name).read_bytes(),
                        'APK sharing page differs from its source: ' + name)
            require(package.read('assets/LICENSE') == (ROOT / 'LICENSE').read_bytes(),
                    'Packaged license differs from the project LICENSE.')
            require('assets/LICENSE-ICON.md' in package.namelist(), 'APK is missing its icon rights notice.')
            require(package.read('assets/LICENSE-ICON.md') == (ROOT / 'LICENSE-ICON.md').read_bytes(),
                    'Packaged icon rights notice differs from the project notice.')
            for name, source in (('pinyin-dictionary.dat', 'app/src/main/assets'),
                                 ('english-dictionary.dat', 'app/src/main/assets'),
                                 ('handwriting/PP-OCRv6_small_rec.onnx', 'app/src/main/assets'),
                                 ('handwriting/alphabet.txt', 'app/src/main/assets'),
                                 ('aosp-pinyin-NOTICE.txt', 'licenses'),
                                 ('frequencywords-CC-BY-SA-4.0.txt', 'licenses'),
                                 ('paddleocr-Apache-2.0.txt', 'licenses'),
                                 ('onnxruntime-MIT.txt', 'licenses'),
                                 ('onnxruntime-ThirdPartyNotices.txt', 'licenses')):
                require('assets/' + name in package.namelist(), 'APK is missing ' + name)
                require(package.read('assets/' + name) == (ROOT / source / name).read_bytes(),
                        'Packaged keyboard asset differs from its source: ' + name)
            require(package.getinfo('assets/handwriting/PP-OCRv6_small_rec.onnx').compress_type == zipfile.ZIP_STORED,
                    'The handwriting model must be stored for memory-mapped loading.')
            for abi in sorted(required_abis):
                for library in ('libonnxruntime.so', 'libonnxruntime4j_jni.so'):
                    require(f'lib/{abi}/{library}' in package.namelist(), f'Handwriting runtime missing for {abi}: {library}')
            require('assets/markdown-assets.sha256.json' in package.namelist(), 'APK is missing its offline Markdown assets.')
            markdown_assets = json.loads(package.read('assets/markdown-assets.sha256.json'))
            for name in ('markdown/index.html', 'markdown/renderer.js', 'markdown/mathjax/tex-mml-svg.js',
                         'markdown/fonts/mathjax-newcm/svg.js', 'markdown-NOTICES.txt'):
                require(name in markdown_assets, 'Markdown asset inventory is incomplete: ' + name)
            for name, digest in markdown_assets.items():
                require('..' not in name and not name.startswith('/'), 'Invalid Markdown asset path.')
                asset = 'assets/' + name
                require(asset in package.namelist(), 'Missing packaged Markdown asset: ' + name)
                require(hashlib.sha256(package.read(asset)).hexdigest() == digest, 'Packaged Markdown checksum differs: ' + name)
            require('assets/browser-assets.sha256.json' in package.namelist(), 'APK is missing its browser capture inventory.')
            browser_assets = json.loads(package.read('assets/browser-assets.sha256.json'))
            for name in ('browser-extension/manifest.json', 'browser-extension/background.js',
                         'browser-extension/content.js', 'browser-extension/bootstrap.html', 'browser-extension/bootstrap.js',
                         'browser-NOTICES.txt'):
                require(name in browser_assets, 'Browser capture inventory is incomplete: ' + name)
            for name, digest in browser_assets.items():
                require('..' not in name and not name.startswith('/'), 'Invalid browser asset path.')
                require('assets/' + name in package.namelist(), 'Missing browser capture asset: ' + name)
                require(hashlib.sha256(package.read('assets/' + name)).hexdigest() == digest, 'Browser asset checksum differs: ' + name)
            extension = json.loads(package.read('assets/browser-extension/manifest.json'))
            require(extension['browser_specific_settings']['gecko']['id'] == 'browser@scriflow.local', 'Unexpected browser extension identity.')
            require(extension['version'] == '1.' + str(version[1]), 'Browser extension must update with every APK versionCode.')
            require('assets/ebook-assets.sha256.json' in package.namelist(), 'APK is missing its offline ebook inventory.')
            ebook_assets = json.loads(package.read('assets/ebook-assets.sha256.json'))
            for name in ('ebook-extension/manifest.json', 'ebook-extension/reader.html', 'ebook-extension/reader.js',
                         'ebook-extension/io.js', 'ebook-extension/djvu.js', 'ebook-extension/vendor/foliate/LICENSE',
                         'ebook-extension/vendor/foliate/vendor/zipjs-LICENSE', 'ebook-extension/vendor/foliate/vendor/fflate-LICENSE',
                         'ebook-extension/vendor/djvu/LICENSE', 'ebook-extension/vendor/djvu/THIRD_PARTY_NOTICES',
                         'ebook-extension/vendor/djvu/djvu_rs_bg.wasm'):
                require(name in ebook_assets, 'Ebook inventory is incomplete: ' + name)
            for name, digest in ebook_assets.items():
                require('..' not in name and not name.startswith('/'), 'Invalid ebook asset path.')
                require('assets/' + name in package.namelist(), 'Missing offline ebook asset: ' + name)
                require(hashlib.sha256(package.read('assets/' + name)).hexdigest() == digest, 'Ebook asset checksum differs: ' + name)
            ebook_extension = json.loads(package.read('assets/ebook-extension/manifest.json'))
            require(ebook_extension['browser_specific_settings']['gecko']['id'] == 'ebooks@scriflow.local'
                    and ebook_extension['version'] == '1.' + str(version[1]), 'Unexpected offline ebook extension identity/version.')
            require("script-src 'self' 'wasm-unsafe-eval';" in ebook_extension['content_security_policy']
                    and "object-src 'none'" in ebook_extension['content_security_policy'], 'Unexpected offline ebook script policy.')
            for name in ('geckoview-MPL-2.0.txt', 'geckoview-third-party.html', 'geckoview-SOURCE.txt'):
                require('assets/' + name in package.namelist(), 'Missing browser engine notice: ' + name)
                require(package.read('assets/' + name) == (ROOT / 'licenses' / name).read_bytes(),
                        'Packaged browser engine notice differs from the reviewed file: ' + name)
            browser_abis = required_abis if args.variant == 'release' else {'arm64-v8a'}
            for abi in sorted(browser_abis):
                require(f'lib/{abi}/libxul.so' in package.namelist(), f'APK is missing the bundled browser engine for {abi}.')
            if args.variant == 'release':
                require(not any(name.startswith('assets/browser-data-fixture/') for name in package.namelist()), 'Release APK contains the browser data test extension.')
        certificate = verify_signature(args.apk, apksigner, args.signature, args.certificate_sha256)
        print(f'Verified {args.apk}: Scriflow {version[0]} ({version[1]}), {args.variant}, {args.signature}.')
        print('Package, API level, permissions, launcher, and component exposure are correct.')
        if certificate:
            print('Signer certificate SHA-256: ' + certificate)
        return 0
    except (VerificationError, OSError, zipfile.BadZipFile, struct.error) as error:
        print(f'APK verification failed: {error}', file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
