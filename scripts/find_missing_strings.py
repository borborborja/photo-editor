"""Report missing translations using the repository's actual Android resource layout."""

import argparse
from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def get_strings(directory):
    strings = {}
    for file in sorted(directory.glob("*.xml")):
        for element in ET.parse(file).getroot().findall("string"):
            name = element.attrib["name"]
            if name in strings:
                raise ValueError(f"Duplicate resource {name} in {directory}")
            strings[name] = element
    return strings


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--res-dir",
        type=Path,
        default=Path(__file__).resolve().parents[1] / "app/src/main/res",
    )
    args = parser.parse_args()
    base = get_strings(args.res_dir / "values")
    if not base:
        parser.error(f"No default strings found in {args.res_dir / 'values'}")
    locales = sorted(
        directory for directory in args.res_dir.glob("values-*")
        if (directory / "strings.xml").is_file()
    )
    if not locales:
        parser.error("No translated string resources found")
    total_missing = 0
    for directory in locales:
        translated = get_strings(directory)
        missing = {
            name: element for name, element in base.items()
            if element.get("translatable") != "false" and name not in translated
        }
        total_missing += len(missing)
        print(f"{directory.name}: {len(missing)} missing")
        for name, element in missing.items():
            print(f"  {name}: {''.join(element.itertext())}")
    return 1 if total_missing else 0


if __name__ == "__main__":
    sys.exit(main())
