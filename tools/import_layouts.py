#!/usr/bin/env python3
"""Import only the layout and language data from a RatsKey checkout."""
import argparse
import json
import re
from pathlib import Path
from xml.etree import ElementTree as ET
NS = "{http://schemas.android.com/apk/res/android}"

def attr(node, name, fallback=None):
    return node.get(NS + name, fallback)

def fraction(value):
    if value.endswith("%p"):
        return float(value[:-2]) / 100
    if value == "0px":
        return 0
    raise ValueError(value)

def resource(value):
    return value.split("/")[-1]

def layout(path):
    root = ET.parse(path).getroot()
    rows = []
    for row in root.findall("Row"):
        keys = []
        for key in row.findall("Key"):
            label = re.sub(r"\\(.)", r"\1", attr(key, "keyLabel", ""))
            code_text = attr(key, "codes")
            codes = [int(s) for s in code_text.split(",")] if code_text else [ord(label[0])] if label else []
            if not codes:
                raise ValueError(f"Missing key output: {path}: {key.attrib}")
            keys.append({
                "label": label, "codes": codes,
                "width": fraction(attr(key, "keyWidth", attr(row, "keyWidth", attr(root, "keyWidth")))),
                "gap": fraction(attr(key, "horizontalGap", attr(row, "horizontalGap", attr(root, "horizontalGap", "0px")))),
                "edges": attr(key, "keyEdgeFlags", "").split("|") + attr(row, "rowEdgeFlags", "").split("|"),
                "modifier": attr(key, "isModifier") == "true",
            })
        rows.append(keys)
    return rows

def main():
    cli = argparse.ArgumentParser()
    cli.add_argument("source", type=Path)
    cli.add_argument("output", type=Path)
    args = cli.parse_args()
    xml = args.source / "app/src/main/res/xml"
    layouts = {p.stem: layout(p) for p in sorted(xml.glob("kbd_*.xml"))}
    languages = {}
    for path in sorted(xml.glob("keyboard_*.xml")):
        k = ET.parse(path).getroot().find("keyboard")
        if k is None: continue
        dictionary = k.find("dictionary")
        mapping = k.find("map")
        languages[k.get("code")] = {
            "label": k.get("label"), "rtl": k.get("rtl") == "true",
            "capitalization": k.get("capitalization", "true") == "true",
            "latin": k.get("latin", "true") == "true",
            "layout": resource(k.find("qwerty").get("id")),
            "alpha": resource(k.find("alpha").get("id")),
            "dictionary": resource(dictionary.get("id")) + ".dic" if dictionary is not None else None,
            "prefixes": {p.get("match"): p.get("output") for p in k.findall("prefix")},
            "nonletters": {p.get("symbol"): p.get("end") == "true" for p in k.findall("nonletter")},
            "mapping": {"offset": int(mapping.get("offset")), "chars": mapping.get("chars")} if mapping is not None else None,
        }
    args.output.write_text(json.dumps({"layouts": layouts, "languages": languages}, ensure_ascii=False, indent=2) + "\n")

if __name__ == "__main__":
    main()
