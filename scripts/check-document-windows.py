#!/usr/bin/env python3
"""Exercise the production window picker, zoom, split and restoration on an API-29 emulator."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from urllib.parse import parse_qs, urlparse
import json
import os
import re
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET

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


def select(label=None, edit=False):
    def bounds():
        shell('uiautomator', 'dump', '/sdcard/scriflow-document-check.xml')
        tree = ET.fromstring(adb('exec-out', 'cat', '/sdcard/scriflow-document-check.xml'))
        for node in tree.iter('node'):
            if (edit and node.get('class') == 'android.widget.EditText') or label in (node.get('text'), node.get('content-desc')):
                return list(map(int, re.findall(r'-?\d+', node.get('bounds'))))
    left, top, right, bottom = wait(bounds, 'Missing control: ' + str(label))
    tap((left + right) / 2, (top + bottom) / 2)


def tap_control(button):
    tap(button['x'] + button['width'] / 2, button['y'] + button['height'] / 2)


def chooser():
    state = fresh_report()
    if state['toolboxCollapsed']:
        tap_control(state['toolboxControls'][0])
        state = fresh_report()
    tap_control(next(b for b in state['toolboxControls'] if b['name'] == 'Open workspace window'))


def exercise(server):
    base = 'http://10.0.2.2:' + str(server.server_port) + '/'
    shell('am', 'force-stop', PACKAGE)
    shell('wm', 'dismiss-keyguard')
    shell('am', 'start', '-W', '-n', ACTIVITY, '--es', 'websiteUrl', base + 'primary', '--ez', 'softwareInk', 'true')
    wait(lambda: server.widths.get('primary'), 'Main website did not render')
    chooser()
    select('Browser')
    select(edit=True)
    shell('input', 'text', base + 'companion')
    select('Open')
    wait(lambda: server.widths.get('companion'), 'Companion website did not render')
    state = fresh_report()
    window, = state['documentWindows']
    assert window['visible'] and window['title'] == 'companion' and window['width'] < state['workspaceWidth']
    if not state['toolboxCollapsed']:
        tap_control(state['toolboxControls'][0])

    density = float(re.findall(r'\d+', shell('wm', 'density'))[-1]) / 160
    def size(percent):
        tap(window['x'] + window['width'] - 17 * density, window['y'] + 16 * density)
        select(str(percent) + '%')
        wanted = (window['width'] - 2 * density) / density * 100 / percent
        wait(lambda: abs(server.widths['companion'] - wanted) < 5, 'Unexpected HTML viewport at ' + str(percent) + '%')

    original = server.widths['primary']
    size(100)
    size(50)
    assert server.widths['primary'] == original
    print('PASS: independent live pages and per-window content size', flush=True)

    def corner(right=False):
        offset = 16 * density
        tap(window['x'] + (window['width'] - offset if right else offset), window['y'] + window['height'] - offset)

    corner()
    select('Position…')
    select('Right')
    state = fresh_report()
    window, = state['documentWindows']
    assert window['x'] == state['workspaceWidth'] and window['position'] == 'RIGHT'
    corner(right=True)
    state = fresh_report()
    assert not state['documentWindows'][0]['visible'] and state['workspaceWidth'] > window['width']
    chooser()
    select('Restore · companion')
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
        body = ('<meta name="viewport" content="width=device-width,initial-scale=1"><title>' + name +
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
