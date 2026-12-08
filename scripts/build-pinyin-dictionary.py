#!/usr/bin/env python3
"""Convert the pinned AOSP PinyinIME word list into Scriflow's offline asset."""

import base64
import gzip
import hashlib
import io
import sys
from pathlib import Path


def main():
    # Gitiles serves the UTF-16 source as base64 with ?format=TEXT.
    source = base64.b64decode(Path(sys.argv[1]).read_bytes())
    if hashlib.sha256(source).hexdigest() != SOURCE_SHA256:
        raise SystemExit('Unexpected AOSP PinyinIME dictionary checksum')

    entries = []
    for line in source.decode('utf-16').splitlines():
        if not line.strip():
            continue
        word, frequency, _, *syllables = line.split()
        entries.append((''.join(syllables), -round(float(frequency) * 100),
                        "'".join(syllables), word))

    # Android's resource packager strips the .gz suffix from assets with that name.
    target = Path(__file__).resolve().parents[1] / 'app/src/main/assets/pinyin-dictionary.dat'
    with target.open('wb') as compressed, gzip.GzipFile(filename='', mode='wb',
            fileobj=compressed, mtime=0) as output, io.TextIOWrapper(output, encoding='utf-8', newline='\n') as text:
        for _, negative_frequency, spelling, word in sorted(entries):
            text.write(f'{spelling}\t{-negative_frequency}\t{word}\n')


SOURCE_SHA256 = '408700f28a56091fa07f3b849a0f134fbfc71e6b2ae9b3f52973a5b076f599ff'

if __name__ == '__main__':
    main()
