#!/usr/bin/env python3
"""Regenerate NotebookDesktopLunarTable.java using Skyfield and the JPL DE440s kernel.

Usage: python scripts/build-desktop-lunar-table.py /path/to/de440s.bsp > /tmp/NotebookDesktopLunarTable.java
Requires Skyfield 1.54. The kernel is available from the NASA/JPL NAIF generic planets archive:
https://naif.jpl.nasa.gov/pub/naif/generic_kernels/spk/planets/de440s.bsp
Kernel SHA-256: c1c7feeab882263fc493a9d5a5b2ddd71b54826cdf65d8d17a76126b260a49f2
Lunar month numbering follows GB/T 33661-2017 (https://openstd.samr.gov.cn/bzgk/std/newGbInfo?hcno=E107EA4DE9725EDF819F33C60A44B296).
"""
from bisect import bisect_left, bisect_right
from contextlib import closing
from datetime import date, timedelta, timezone
from pathlib import Path
import sys

from skyfield import almanac
from skyfield.api import load, load_file
from skyfield.framelib import ecliptic_frame


FIRST_YEAR, LAST_YEAR = 1901, 2100
CHINA_TIME = timezone(timedelta(hours=8))


def civil_date(time):
    y, m, d, h, _, _ = time.utc
    if (y, m, d) < (1972, 1, 1):
        # Before the modern UTC scale, use Earth rotation time for this calculation.
        y, m, d, h, _, _ = time.ut1_calendar()
        return date(y, m, d) + timedelta(days=int(h >= 16))
    # Modern predictions use the leap seconds published in Skyfield's timescale.
    return time.astimezone(CHINA_TIME).date()


def calculate(ephemeris):
    ts = load.timescale(builtin=True)
    start, end = ts.utc(FIRST_YEAR - 2, 1, 1), ts.utc(LAST_YEAR + 2, 2, 1)

    def lunar_half(time):
        return almanac.moon_phase(ephemeris, time).degrees >= 180

    def solar_sector(time):
        sun = ephemeris['earth'].at(time).observe(ephemeris['sun']).apparent()
        _, longitude, _ = sun.frame_latlon(ecliptic_frame)
        return (longitude.degrees // 15).astype(int)

    lunar_half.step_days = 10
    solar_sector.step_days = 14
    moon_times, lunar_halves = almanac.find_discrete(start, end, lunar_half)
    solar_times, sectors = almanac.find_discrete(start, end, solar_sector)
    moons = [civil_date(t) for t, half in zip(moon_times, lunar_halves) if not half]
    solar = [(civil_date(t), sector) for t, sector in zip(solar_times, sectors)]
    return moons, solar


def lunar_years(moons, solar):
    mid_terms = [day for day, sector in solar if sector % 2 == 0]
    winters = [bisect_right(moons, day) - 1 for day, sector in solar if sector == 18]
    numbered = {}
    for first, after in zip(winters, winters[1:]):
        assert after - first in (12, 13)
        leap = -1
        if after - first == 13:
            leap = next(i for i in range(first + 1, after)
                        if mid_terms[bisect_left(mid_terms, moons[i])] >= moons[i + 1])
        month = 10
        for i in range(first, after):
            if i != leap:
                month = month % 12 + 1
            numbered[i] = month, i == leap

    new_years = [i for i, value in numbered.items() if value == (1, False)]
    for first, after in zip(new_years, new_years[1:]):
        year = moons[first].year
        if not FIRST_YEAR - 1 <= year <= LAST_YEAR:
            continue
        day_of_year = moons[first].timetuple().tm_yday
        assert 0 < day_of_year < 64
        leap_month = 0
        long_months = 0
        for i in range(first, after):
            days = (moons[i + 1] - moons[i]).days
            assert days in (29, 30)
            if days == 30:
                long_months |= 1 << (i - first)
            if numbered[i][1]:
                leap_month = numbered[i][0]
        assert after - first == (13 if leap_month else 12)
        yield year, day_of_year | (leap_month << 6) | (long_months << 10)


def write_table(moons, solar):
    print('package org.eink.inkprobe.notebook;\n')
    print('/** Generated dates from JPL DE440s. See scripts/build-desktop-lunar-table.py. */')
    print('final class NotebookDesktopLunarTable {')
    print(f'    static final int FIRST_YEAR = {FIRST_YEAR}, LAST_YEAR = {LAST_YEAR};')
    print('    // One entry per lunar year beginning with 1900. Low to high bits: Gregorian day of')
    print('    // Lunar New Year (6), repeated month (4, zero if none), and 30-day month flags (13).')
    print('    private static final int[] LUNAR_YEARS = {')
    years = dict(lunar_years(moons, solar))
    assert len(years) == LAST_YEAR - FIRST_YEAR + 2
    first = FIRST_YEAR - 1
    for year in range(first, LAST_YEAR + 1, 8):
        print('        ' + ', '.join(f'0x{years[y]:06x}' for y in range(year, min(year + 8, LAST_YEAR + 1))) + ',')
    print('    };\n')
    print('    // Two solar-term days of month per Gregorian month, from January through December.')
    print('    // Each day is stored as a single base-36 digit.')
    print('    private static final String[] SOLAR_DAYS = {')
    digits = '0123456789abcdefghijklmnopqrstuvwxyz'
    by_year = {}
    for day, _ in solar:
        by_year.setdefault(day.year, []).append(day)
    for year in range(FIRST_YEAR, LAST_YEAR + 1):
        days = by_year[year]
        assert [day.month for day in days] == [m for m in range(1, 13) for _ in range(2)]
        print('        "' + ''.join(digits[day.day] for day in days) + f'", // {year}')
    print('    };\n')
    print('    static int lunarYear(int year) { return LUNAR_YEARS[year - FIRST_YEAR + 1]; }')
    print('    static int termDay(int year, int term) {')
    print('        return Character.digit(SOLAR_DAYS[year - FIRST_YEAR].charAt(term), 36);')
    print('    }\n')
    print('    private NotebookDesktopLunarTable() { }')
    print('}')


if __name__ == '__main__':
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    with closing(load_file(str(Path(sys.argv[1]).resolve(strict=True)))) as ephemeris:
        write_table(*calculate(ephemeris))
