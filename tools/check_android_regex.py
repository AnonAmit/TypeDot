"""Check the engine's Kotlin regex literals against ICU, independent of the JDK.

Run on Linux with libicu installed. Android uses ICU syntax but Robolectric
delegates java.util.regex to the host JDK. This check covers literal patterns
only and cannot validate a specific device's version of ICU.
"""
import ctypes as c
from ctypes.util import find_library
import json
from pathlib import Path
import re
import sys


def main():
    library = find_library("icui18n")
    if not library:
        raise SystemExit("Install the ICU runtime to run this check.")
    icu = c.CDLL(library)
    suffix = "_" + library.split(".")[-1]
    compile_pattern = getattr(icu, "uregex_open" + suffix)
    compile_pattern.argtypes = [c.c_char_p, c.c_int32, c.c_uint32, c.c_void_p, c.POINTER(c.c_int32)]
    compile_pattern.restype = c.c_void_p
    close = getattr(icu, "uregex_close" + suffix)
    close.argtypes = [c.c_void_p]
    close.restype = None
    describe = getattr(icu, "u_errorName" + suffix)
    describe.restype = c.c_char_p
    literal = re.compile(r'\bRegex\((""".*?"""|"(?:[^"\\]|\\.)*")\)')
    failures = checked = 0
    root = Path(__file__).resolve().parents[1] / "engine/src/main/kotlin"
    for file in sorted(root.rglob("*.kt")):
        for n, line in enumerate(file.read_text().splitlines(), 1):
            for match in literal.finditer(line):
                token = match.group(1)
                pattern = token[3:-3] if token.startswith('"""') else json.loads(token)
                buf = pattern.encode("utf-16-le" if sys.byteorder == "little" else "utf-16-be")
                error = c.c_int32(0)
                obj = compile_pattern(buf, len(buf) // 2, 0, None, c.byref(error))
                checked += 1
                if not obj or error.value > 0:
                    failures += 1
                    print(f"{file.name}:{n} {describe(error.value).decode()}")
                if obj:
                    close(obj)
    print(f"{library} checked {checked} literal patterns, {failures} rejected")
    if not checked or failures:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
