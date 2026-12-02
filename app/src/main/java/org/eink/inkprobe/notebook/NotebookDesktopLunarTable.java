package org.eink.inkprobe.notebook;

/** Generated dates from JPL DE440s. See scripts/build-desktop-lunar-table.py. */
final class NotebookDesktopLunarTable {
    static final int FIRST_YEAR = 1901, LAST_YEAR = 2100;
    // One entry per lunar year beginning with 1900. Low to high bits: Gregorian day of
    // Lunar New Year (6), repeated month (4, zero if none), and 30-day month flags (13).
    private static final int[] LUNAR_YEARS = {
        0x5b4a1f, 0x1d4832, 0x3a9427, 0x59295d, 0x192c2f, 0x2a6c23, 0x555919, 0x15a82c,
        0x2d6421, 0x5d4896, 0x1d4829, 0x6c959e, 0x2c9431, 0x292c25, 0x4aad5a, 0x2ab42d,
        0x15a823, 0x2da497, 0x36a42a, 0x7649e0, 0x364833, 0x349427, 0x69355c, 0x29582f,
        0x0ad824, 0x56d518, 0x1b502c, 0x3aa421, 0x7a4897, 0x3a4829, 0x34999e, 0x14ac30,
        0x295c25, 0x4ad95a, 0x2d682d, 0x1b5023, 0x3b24d8, 0x1d242a, 0x5a4ddf, 0x2a4c32,
        0x14ac27, 0x296d9b, 0x2ab42e, 0x15a824, 0x6d5519, 0x2e902c, 0x2d2421, 0x6a4c96,
        0x2a5429, 0x54b5dd, 0x14d830, 0x2ab425, 0x56a95b, 0x16c82d, 0x369422, 0x7528d8,
        0x35282b, 0x2a561f, 0x2a5c31, 0x155827, 0x2ad59c, 0x2b542e, 0x1b4824, 0x3a9519,
        0x3a942c, 0x192821, 0x325cd5, 0x2a6c28, 0x5569de, 0x15a830, 0x2da425, 0x5d495b,
        0x2d482e, 0x2c9422, 0x592d17, 0x292c2a, 0x52ae1f, 0x0ab431, 0x15b426, 0x2da59c,
        0x36a42f, 0x364824, 0x749519, 0x34942c, 0x6936a1, 0x295833, 0x0ad828, 0x16d59d,
        0x1b5430, 0x3aa425, 0x7a495b, 0x3a482e, 0x349823, 0x2958d7, 0x295c29, 0x535a1f,
        0x0d6832, 0x1b5426, 0x5b255c, 0x1d242f, 0x1a4c24, 0x54ad18, 0x14ac2b, 0x296c20,
        0x556896, 0x15a828, 0x6d55dd, 0x2e9031, 0x2d2426, 0x6a4d5a, 0x2a542d, 0x14b422,
        0x2ab517, 0x2ad429, 0x56aa5f, 0x174832, 0x369427, 0x75299c, 0x35282f, 0x325424,
        0x54b919, 0x15582b, 0x2ad420, 0x56c896, 0x1b4829, 0x3a959d, 0x1c9430, 0x192c25,
        0x325d5a, 0x32ac2c, 0x156822, 0x2b58d7, 0x2da42a, 0x5d4adf, 0x2d4832, 0x2c9427,
        0x692d9c, 0x292c2e, 0x12ac23, 0x156d58, 0x16b42b, 0x2da820, 0x6d4896, 0x364829,
        0x7495de, 0x349430, 0x295425, 0x52b55a, 0x12d82d, 0x16d421, 0x36a8d7, 0x3b242a,
        0x7a4a20, 0x3a4832, 0x349827, 0x29599c, 0x295c2e, 0x135823, 0x1b5518, 0x1d542b,
        0x1d2421, 0x3a4cd5, 0x1a4c28, 0x54addd, 0x14ac30, 0x296c24, 0x55695a, 0x15a82d,
        0x2d9422, 0x5d2917, 0x2d282a, 0x6a561f, 0x2a5432, 0x14b426, 0x2ab59b, 0x2ad42e,
        0x16a824, 0x2e9518, 0x36942b, 0x352821, 0x7254d6, 0x325828, 0x6539dd, 0x155830,
        0x2ad425, 0x56c95a, 0x1b482d, 0x3a9422, 0x392918, 0x1a2c29, 0x325e1e, 0x12ac31,
        0x156c26, 0x2b599b, 0x2da82e, 0x1d4824, 0x5c9519, 0x2c942b, 0x2a2c20, 0x526c95,
        0x12ac28,
    };

    // Two solar-term days of month per Gregorian month, from January through December.
    // Each day is stored as a single base-36 digit.
    private static final String[] SOLAR_DAYS = {
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1901
        "6l5j6l6l6m7m8o8o8o9o8n8n", // 1902
        "6l5k7m6l7m7m8o9o9o9o8n8n", // 1903
        "7l5k6l5k6l6m7n8n8n9o8n7m", // 1904
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1905
        "6l5j6l6l6m6m8o8o8o9o8n8n", // 1906
        "6l5k7m6l7m7m8o9o9o9o8n8n", // 1907
        "7l5k6l5k6l6m7n8n8n9o8n7m", // 1908
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1909
        "6l5j6l6l6m6m8o8o8o9o8n8n", // 1910
        "6l5k7m6l7m7m8o9o9o9o8n8n", // 1911
        "7l5k6l5k6l6m7n8n8n9o8m7m", // 1912
        "6k4j6l5l6m6m8n8o8n9o8n8m", // 1913
        "6l4j6l5l6m6m8o8o8o9o8n8n", // 1914
        "6l5k6m6l6m7m8o8o9o9o8n8n", // 1915
        "6l5k6l5k6l6m7n8n8n8o8m7m", // 1916
        "6k4j6l5l6l6m8n8o8n9o8n8m", // 1917
        "6l4j6l5l6m6m8o8o8o9o8n8m", // 1918
        "6l5k6m6l6m7m8o8o9o9o8n8n", // 1919
        "6l5k6l5k6l6m7n8n8n8o8m7m", // 1920
        "6k4j6l5k6l6m8n8o8n9o8n7m", // 1921
        "6l4j6l5l6m6m8o8o8o9o8n8m", // 1922
        "6l5j6l6l6m7m8o8o9o9o8n8n", // 1923
        "6l5k6l5k6l6m7n8n8n8o8m7m", // 1924
        "6k4j6l5k6l6m8n8o8n9o8n7m", // 1925
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1926
        "6l5j6l6l6m7m8o8o9o9o8n8n", // 1927
        "6l5k6l5k6l6m7n8n8n8n7m7m", // 1928
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1929
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1930
        "6l5j6l6l6m7m8o8o8o9o8n8n", // 1931
        "6l5k6l5k6l6l7n8n8n8n7m7m", // 1932
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1933
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1934
        "6l5j6l6l6m6m8o8o8o9o8n8n", // 1935
        "6l5k6l5k6l6l7n8n8n8n7m7m", // 1936
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1937
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1938
        "6l5j6l6l6m6m8o8o8o9o8n8n", // 1939
        "6l5k6l5k6l6l7n8n8n8n7m7m", // 1940
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1941
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1942
        "6l5j6l6l6m6m8o8o8o9o8n8n", // 1943
        "6l5k6l5k5l6l7n8n8n8n7m7m", // 1944
        "6k4j6l5k6l6m7n8n8n8o8m7m", // 1945
        "6k4j6l5l6m6m8n8o8n9o8n8m", // 1946
        "6l4j6l5l6m6m8o8o8o9o8n8n", // 1947
        "6l5k5l5k5l6l7n7n8n8n7m7m", // 1948
        "5k4j6l5k6l6m7n8n8n8o8m7m", // 1949
        "6k4j6l5k6l6m8n8o8n9o8n8m", // 1950
        "6l4j6l5l6m6m8o8o8o9o8n8n", // 1951
        "6l5k5l5k5l6l7n7n8n8n7m7m", // 1952
        "5k4j6l5k6l6m7n8n8n8o8m7m", // 1953
        "6k4j6l5k6l6m8n8o8n9o8n7m", // 1954
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1955
        "6l5k5k5k5l6l7n7n8n8n7m7m", // 1956
        "5k4j6l5k6l6m7n8n8n8o8m7m", // 1957
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1958
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1959
        "6l5j5k5k5l6l7n7n7n8n7m7m", // 1960
        "5k4j6l5k6l6l7n8n8n8n7m7m", // 1961
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1962
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1963
        "6l5j5k5k5l6l7n7n7n8n7m7m", // 1964
        "5k4j6l5k6l6l7n8n8n8n7m7m", // 1965
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1966
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1967
        "6l5j5k5k5l5l7n7n7n8n7m7m", // 1968
        "5k4j6l5k6l6l7n8n8n8n7m7m", // 1969
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1970
        "6l4j6l5l6m6m8n8o8o9o8n8m", // 1971
        "6l5j5k5k5l5l7n7n7n8n7m7m", // 1972
        "5k4j6l5k5l6l7n8n8n8n7m7m", // 1973
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1974
        "6l4j6l5l6m6m8n8o8n9o8n8m", // 1975
        "6l5j5k4k5l5l7n7n7n8n7m7m", // 1976
        "5k4j6l5k5l6l7n7n8n8n7m7m", // 1977
        "6k4j6l5k6l6m7n8n8n8o8n7m", // 1978
        "6k4j6l5l6l6m8n8o8n9o8n8m", // 1979
        "6l5j5k4k5l5l7n7n7n8n7m7m", // 1980
        "5k4j6l5k5l6l7n7n8n8n7m7m", // 1981
        "6k4j6l5k6l6m7n8n8n8o8m7m", // 1982
        "6k4j6l5k6l6m8n8o8n9o8n8m", // 1983
        "6l4j5k4k5l5l7m7n7n8n7m7m", // 1984
        "5k4j5l5k5l6l7n7n8n8n7m7m", // 1985
        "5k4j6l5k6l6m7n8n8n8o8m7m", // 1986
        "6k4j6l5k6l6m7n8o8n9o8n7m", // 1987
        "6l4j5k4k5l5l7m7n7n8n7m7l", // 1988
        "5k4j5k5k5l6l7n7n7n8n7m7m", // 1989
        "5k4j6l5k6l6l7n8n8n8o8m7m", // 1990
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1991
        "6l4j5k4k5l5l7m7n7n8n7m7l", // 1992
        "5k4i5k5k5l6l7n7n7n8n7m7m", // 1993
        "5k4j6l5k6l6l7n8n8n8n7m7m", // 1994
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1995
        "6l4j5k4k5l5l7m7n7n8n7m7l", // 1996
        "5k4i5k5k5l5l7n7n7n8n7m7m", // 1997
        "5k4j6l5k6l6l7n8n8n8n7m7m", // 1998
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 1999
        "6l4j5k4k5l5l7m7n7n8n7m7l", // 2000
        "5k4i5k5k5l5l7n7n7n8n7m7m", // 2001
        "5k4j6l5k6l6l7n8n8n8n7m7m", // 2002
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 2003
        "6l4j5k4k5l5l7m7n7n8n7m7l", // 2004
        "5k4i5k5k5l5l7n7n7n8n7m7m", // 2005
        "5k4j6l5k5l6l7n7n8n8n7m7m", // 2006
        "6k4j6l5k6l6m7n8n8n9o8n7m", // 2007
        "6l4j5k4k5l5l7m7n7m8n7m7l", // 2008
        "5k4i5k4k5l5l7n7n7n8n7m7m", // 2009
        "5k4j6l5k5l6l7n7n8n8n7m7m", // 2010
        "6k4j6l5k6l6m7n8n8n8o8n7m", // 2011
        "6l4j5k4k5k5l7m7n7m8n7m7l", // 2012
        "5k4i5k4k5l5l7m7n7n8n7m7m", // 2013
        "5k4j6l5k5l6l7n7n8n8n7m7m", // 2014
        "6k4j6l5k6l6m7n8n8n8o8m7m", // 2015
        "6k4j5k4j5k5l7m7n7m8n7m7l", // 2016
        "5k3i5k4k5l5l7m7n7n8n7m7m", // 2017
        "5k4j5l5k5l6l7n7n8n8n7m7m", // 2018
        "5k4j6l5k6l6l7n8n8n8o8m7m", // 2019
        "6k4j5k4j5k5l6m7m7m8n7m7l", // 2020
        "5k3i5k4k5l5l7m7n7n8n7m7l", // 2021
        "5k4j5k5k5l6l7n7n7n8n7m7m", // 2022
        "5k4j6l5k6l6l7n8n8n8o8m7m", // 2023
        "6k4j5k4j5k5l6m7m7m8n7m6l", // 2024
        "5k3i5k4k5l5l7m7n7n8n7m7l", // 2025
        "5k4i5k5k5l5l7n7n7n8n7m7m", // 2026
        "5k4j6l5k6l6l7n8n8n8n7m7m", // 2027
        "6k4j5k4j5k5l6m7m7m8n7m6l", // 2028
        "5k3i5k4k5l5l7m7n7n8n7m7l", // 2029
        "5k4i5k5k5l5l7n7n7n8n7m7m", // 2030
        "5k4j6l5k6l6l7n8n8n8n7m7m", // 2031
        "6k4j5k4j5k5l6m7m7m8n7m6l", // 2032
        "5k3i5k4k5l5l7m7n7n8n7m7l", // 2033
        "5k4i5k5k5l5l7n7n7n8n7m7m", // 2034
        "5k4j6l5k5l6l7n7n8n8n7m7m", // 2035
        "6k4j5k4j5k5l6m7m7m8n7m6l", // 2036
        "5k3i5k4k5l5l7m7n7n8n7m7l", // 2037
        "5k4i5k5k5l5l7n7n7n8n7m7m", // 2038
        "5k4j6l5k5l6l7n7n8n8n7m7m", // 2039
        "6k4j5k4j5k5l6m7m7m8n7m6l", // 2040
        "5k3i5k4k5k5l7m7n7m8n7m7l", // 2041
        "5k4i5k4k5l5l7n7n7n8n7m7m", // 2042
        "5k4j6l5k5l6l7n7n8n8n7m7m", // 2043
        "6k4j5k4j5k5l6m7m7m7n7m6l", // 2044
        "5k3i5k4j5k5l7m7n7m8n7m7l", // 2045
        "5k4i5k4k5l5l7m7n7n8n7m7m", // 2046
        "5k4j6l5k5l6l7n7n8n8n7m7m", // 2047
        "6k4j5k4j5k5k6m7m7m7n7l6l", // 2048
        "5j3i5k4j5k5l6m7m7m8n7m7l", // 2049
        "5k3i5k4k5l5l7m7n7n8n7m7m", // 2050
        "5k4j5k5k5l6l7n7n7n8n7m7m", // 2051
        "5k4j5k4j5k5k6m7m7m7n7l6l", // 2052
        "5j3i5k4j5k5l6m7m7m8n7m7l", // 2053
        "5k3i5k4k5l5l7m7n7n8n7m7m", // 2054
        "5k4j5k5k5l5l7n7n7n8n7m7m", // 2055
        "5k4j5k4j5k5k6m7m7m7n7l6l", // 2056
        "5j3i5k4j5k5l6m7m7m8n7m6l", // 2057
        "5k3i5k4k5l5l7m7n7n8n7m7l", // 2058
        "5k4j5k5k5l5l7n7n7n8n7m7m", // 2059
        "5k4j5k4j5k5k6m7m7m7m6l6l", // 2060
        "5j3i5k4j5k5l6m7m7m8n7m6l", // 2061
        "5k3i5k4k5l5l7m7n7n8n7m7l", // 2062
        "5k4i5k5k5l5l7n7n7n8n7m7m", // 2063
        "5k4j5k4j5k5k6m7m7m7m6l6l", // 2064
        "5j3i5k4j5k5l6m7m7m8n7m6l", // 2065
        "5k3i5k4k5l5l7m7n7n8n7m7l", // 2066
        "5k4i5k5k5l5l7n7n7n8n7m7m", // 2067
        "5k4j5k4j4k5k6m6m7m7m6l6l", // 2068
        "5j3i5k4j5k5l6m7m7m8n7m6l", // 2069
        "5k3i5k4k5k5l7m7n7m8n7m7l", // 2070
        "5k4i5k5k5l5l7n7n7n8n7m7m", // 2071
        "5k4j5k4j4k5k6m6m7m7m6l6l", // 2072
        "5j3i5k4j5k5l6m7m7m7n7m6l", // 2073
        "5k3i5k4k5k5l7m7n7m8n7m7l", // 2074
        "5k4i5k4k5l5l7m7n7n8n7m7m", // 2075
        "5k4j5k4j4k5k6m6m7m7m6l6l", // 2076
        "5j3i5k4j5k5l6m7m7m7n7m6l", // 2077
        "5k3i5k4j5k5l6m7n7m8n7m7l", // 2078
        "5k4i5k4k5l5l7m7n7n8n7m7m", // 2079
        "5k4j5k4j4k5k6m6m7m7m6l6l", // 2080
        "5j3i5k4j5k5k6m7m7m7n7l6l", // 2081
        "5k3i5k4j5k5l6m7m7m8n7m7l", // 2082
        "5k3i5k4k5l5l7m7n7n8n7m7m", // 2083
        "5k4j4k4j4k5k6m6m6m7m6l6l", // 2084
        "4j3i5k4j5k5k6m7m7m7n7l6l", // 2085
        "5j3i5k4j5k5l6m7m7m8n7m7l", // 2086
        "5k3i5k4k5l5l7m7n7n8n7m7m", // 2087
        "5k4j4j4j4k4k6m6m6m7m6l6l", // 2088
        "4j3i5k4j5k5k6m7m7m7n7l6l", // 2089
        "5j3i5k4j5k5l6m7m7m8n7m6l", // 2090
        "5k3i5k4k5l5l7m7n7n8n7m7l", // 2091
        "5k4j4j4j4k4k6m6m6m7m6l6l", // 2092
        "4j3i5k4j5k5k6m7m7m7m6l6l", // 2093
        "5j3i5k4j5k5l6m7m7m8n7m6l", // 2094
        "5k3i5k4k5l5l7m7n7n8n7m7l", // 2095
        "5k4i4j4j4k4k6m6m6m7m6l6l", // 2096
        "4j3i5k4j5k5k6m6m7m7m6l6l", // 2097
        "5j3i5k4j5k5l6m7m7m8n7m6l", // 2098
        "5k3i5k4k5l5l7m7n7n8n7m7l", // 2099
        "5k4i5k5k5l5l7n7n7n8n7m7m", // 2100
    };

    static int lunarYear(int year) { return LUNAR_YEARS[year - FIRST_YEAR + 1]; }
    static int termDay(int year, int term) {
        return Character.digit(SOLAR_DAYS[year - FIRST_YEAR].charAt(term), 36);
    }

    private NotebookDesktopLunarTable() { }
}
