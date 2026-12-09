#!/usr/bin/env python3
"""Convert the pinned FrequencyWords English list to the keyboard's asset."""

import gzip
import hashlib
import io
import re
import sys
from pathlib import Path


def main():
    source = Path(sys.argv[1]).read_bytes()
    if hashlib.sha256(source).hexdigest() != SOURCE_SHA256:
        raise SystemExit('Unexpected FrequencyWords English list checksum')
    words = {}
    for line in source.decode('utf-8').splitlines():
        word, _ = line.rsplit(' ', 1)
        if re.fullmatch("[a-z]+(?:'[a-z]+)*", word) and 3 <= len(word) <= 32 and word not in words:
            words[word] = len(words)
            if len(words) == 24000:
                break

    target = Path(__file__).resolve().parents[1] / 'app/src/main/assets/english-dictionary.dat'
    with target.open('wb') as compressed, gzip.GzipFile(filename='', mode='wb',
            fileobj=compressed, mtime=0) as output, io.TextIOWrapper(output, encoding='utf-8', newline='\n') as text:
        text.write('# FrequencyWords by Hermit Dave, derived from OpenSubtitles 2018.\n'
                   '# https://github.com/hermitdave/FrequencyWords\n'
                   '# Filtered, ranked and sorted by Scriflow under CC BY-SA 4.0.\n'
                   '# https://creativecommons.org/licenses/by-sa/4.0/\n')
        for word, rank in sorted(words.items()):
            text.write(f'{word}\t{rank}\n')


SOURCE_SHA256 = '5351ff405b1126ef555791dd4d9798a48e3e9a501a9fc481a9da957752cfb458'

if __name__ == '__main__':
    main()
