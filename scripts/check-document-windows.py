#!/usr/bin/env python3
"""Exercise the browser start page, shared tabs, offline reading and window controls on Android."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from io import BytesIO
from threading import Thread
from urllib.parse import parse_qs, urlparse
import json
import os
import re
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET
from PIL import Image

PACKAGE = 'org.eink.inkprobe'
ACTIVITY = PACKAGE + '/.notebook.NotebookBrowserSelfTestActivity'
SERIAL = os.environ.get('ANDROID_SERIAL', 'emulator-5554')


def adb(*args):
    return subprocess.check_output(['adb', '-s', SERIAL, *args])


def shell(*args):
    return adb('shell', shlex.join(list(map(str, args)))).decode().strip()


def wait(read, description):
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        result = read()
        if result:
            return result
        time.sleep(.25)
    raise AssertionError(description)


def report():
    try:
        return json.loads(adb('exec-out', 'run-as', PACKAGE, 'cat', 'files/browser-test.json'))
    except (ValueError, subprocess.CalledProcessError):
        return {}


def fresh_report():
    previous = report().get('time', 0)
    shell('am', 'start', '-n', ACTIVITY, '-f', '0x20000000')
    def newer():
        value = report()
        return value if value.get('time', 0) > previous else None
    return wait(newer, 'Browser report did not update')


def tap(x, y):
    shell('input', 'tap', int(x), int(y))
    time.sleep(.3)


def locate(label, edit=False, scroll=None):
    def bounds():
        shell('uiautomator', 'dump', '/sdcard/scriflow-document-check.xml')
        tree = ET.fromstring(adb('exec-out', 'cat', '/sdcard/scriflow-document-check.xml'))
        for node in tree.iter('node'):
            if (not edit or node.get('class') == 'android.widget.EditText') and label in (node.get('text'), node.get('content-desc')):
                return list(map(int, re.findall(r'-?\d+', node.get('bounds'))))
        if scroll is not None:
            x = scroll['x'] + scroll['width'] // 2
            y = scroll['y']
            shell('input', 'swipe', x, y + scroll['height'] * 3 // 4, x, y + scroll['height'] // 4, 450)
    return wait(bounds, 'Missing control: ' + label)


def select(label, edit=False, scroll=None):
    left, top, right, bottom = locate(label, edit, scroll)
    tap((left + right) / 2, (top + bottom) / 2)


def tap_control(button):
    tap(button['x'] + button['width'] / 2, button['y'] + button['height'] / 2)


def expanded_tools():
    state = fresh_report()
    if state['toolboxCollapsed']:
        tap_control(state['toolboxControls'][0])
        state = fresh_report()
    return state


def open_browser_window():
    state = expanded_tools()
    tap_control(next(b for b in state['toolboxControls'] if b['name'] == 'Open browser window'))


def saved_ids():
    listing = subprocess.run(['adb', '-s', SERIAL, 'shell', 'run-as', PACKAGE, 'ls', 'files/websites'],
                             capture_output=True, text=True).stdout.split()
    return {name for name in listing if re.fullmatch(r'[0-9a-f-]{36}', name)}


def exercise(server):
    base = 'http://10.0.2.2:' + str(server.server_port) + '/'
    primary_title = 'primary ' + str(server.server_port)
    companion_title = 'companion ' + str(server.server_port)
    shell('am', 'force-stop', PACKAGE)
    shell('wm', 'dismiss-keyguard')
    shell('am', 'start', '-W', '-n', ACTIVITY, '--es', 'websiteUrl', base + 'primary', '--ez', 'softwareInk', 'true')
    wait(lambda: server.widths.get('primary'), 'Main website did not render')
    expanded_tools()
    before = saved_ids()
    shell('am', 'start', '-n', ACTIVITY, '-f', '0x20000000', '--es', 'click', 'Save page for offline reading')
    wait(lambda: saved_ids() - before, 'Main browser could not save the test page')
    open_browser_window()
    state = fresh_report()
    window, = state['documentWindows']
    assert window['home'] and window['visible'], window
    if not state['toolboxCollapsed']:
        tap_control(state['toolboxControls'][0])
    locate('Pinned websites')
    select('Search or enter a website', edit=True)
    shell('input', 'text', base + 'companion')
    select('Search or open website')
    wait(lambda: server.widths.get('companion'), 'Companion website did not render')
    state = fresh_report()
    window, = state['documentWindows']
    assert window['visible'] and not window['home'] and window['width'] < state['workspaceWidth']
    assert any(tab['url'] == base + 'companion' for tab in state['tabs']), state['tabs']
    print('PASS: shared start page, pinned websites and live tab catalog', flush=True)

    density = float(re.findall(r'\d+', shell('wm', 'density'))[-1]) / 160
    def page_color(pixel):
        red, green, blue = pixel
        return red > 150 and green < 98 and blue < 98

    x, y = window['x'], window['y']
    inset = max(1, int(1.25 * density))

    def painted_frame():
        image = Image.open(BytesIO(adb('exec-out', 'screencap', '-p'))).convert('RGB')
        center = x + window['width'] // 2
        return image if any(page_color(image.getpixel((center, y + line))) for line in (35, 100, 300)) else None

    painted = wait(painted_frame, 'The floating Gecko page did not paint its red background')
    assert not page_color(painted.getpixel((x + inset, y + inset)))
    assert not page_color(painted.getpixel((x + window['width'] - inset - 1, y + inset)))
    print('PASS: webpage pixels stay inside the rounded floating window', flush=True)

    def size(percent):
        select('Browser content size')
        select(str(percent) + '%')
        shell('input', 'keyevent', 'BACK')
        wanted = (window['width'] - 4 * density) / density * 100 / percent
        wait(lambda: abs(server.widths['companion'] - wanted) < 5, 'Unexpected HTML viewport at ' + str(percent) + '%')

    original = server.widths['primary']
    size(100)
    size(50)
    assert server.widths['primary'] == original
    _, address_top, _, address_bottom = locate('Website address', edit=True)
    for label in ['Browser options; drag to move floating window', 'Browser content size']:
        _, top, _, bottom = locate(label)
        assert abs(top - address_top) <= density and abs(bottom - address_bottom) <= density, (label, top, bottom)
    assert abs(address_bottom - (window['y'] + window['height'])) <= 2 * density
    print('PASS: independent content size and one bottom toolbar row', flush=True)

    select('Browser start page')
    select('Saved websites')
    select('Read offline: ' + primary_title)
    offline, = fresh_report()['documentWindows']
    assert offline['offline'] and offline['url'] == base + 'primary', offline
    select('Browser start page')
    select('Tabs')
    select('Open tab ' + companion_title, scroll=window)
    assert fresh_report()['documentWindows'][0]['url'] == base + 'companion'
    print('PASS: offline reading and switching back to a shared tab inside the window', flush=True)

    right = window['x'] + window['width'] - round(7 * density)
    bottom = window['y'] + window['height'] - round(7 * density)
    tap(right, bottom)
    assert fresh_report()['documentWindows'][0]['visible'], 'Corner tap minimized the window'
    shell('input', 'swipe', right, bottom, right - round(32 * density), bottom - round(30 * density), 400)
    resized, = fresh_report()['documentWindows']
    assert resized['width'] < window['width'] and resized['height'] < window['height'], resized
    assert abs(resized['x'] - window['x']) <= 1 and abs(resized['y'] - window['y']) <= 1, resized
    select('Browser options; drag to move floating window')
    select('Position browser')
    select('Dock right')
    state = fresh_report()
    window, = state['documentWindows']
    assert window['x'] == state['workspaceWidth'] and window['position'] == 'RIGHT'
    select('Browser options; drag to move floating window')
    select('Minimize browser')
    state = fresh_report()
    assert not state['documentWindows'][0]['visible'] and state['workspaceWidth'] > window['width']
    open_browser_window()
    select('Restore · ' + companion_title)
    assert fresh_report()['documentWindows'][0]['visible']
    shell('am', 'start', '-n', ACTIVITY, '-f', '0x20000000', '--ez', 'recreate', 'true')
    time.sleep(4)
    window, = fresh_report()['documentWindows']
    assert window['visible'] and window['position'] == 'RIGHT'
    print('PASS: split, minimize, restore and Activity recreation', flush=True)


class Page(BaseHTTPRequestHandler):
    def do_GET(self):
        target = urlparse(self.path)
        if target.path == '/width':
            values = parse_qs(target.query)
            self.server.widths[values['page'][0]] = int(values['w'][0])
            self.send_response(204)
            self.end_headers()
            return
        name = target.path.strip('/')
        if name not in ('primary', 'companion'):
            self.send_error(404)
            return
        style = '<style>html,body{background:#c63425}</style>' if name == 'companion' else ''
        body = ('<meta name="viewport" content="width=device-width,initial-scale=1">' + style + '<title>' + name + ' ' + str(self.server.server_port) +
                '</title><h1>' + name + '</h1><script>function report(){fetch("/width?page=' + name +
                '&w="+innerWidth)}addEventListener("resize",report);report()</script>').encode()
        self.send_response(200)
        self.send_header('Content-Type', 'text/html')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


if __name__ == '__main__':
    if shell('getprop', 'ro.kernel.qemu') != '1':
        raise SystemExit('This check requires a disposable emulator.')
    with ThreadingHTTPServer(('127.0.0.1', 0), Page) as server:
        server.widths = {}
        Thread(target=server.serve_forever, daemon=True).start()
        try:
            exercise(server)
        finally:
            server.shutdown()
            shell('am', 'force-stop', PACKAGE)
