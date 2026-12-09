#!/usr/bin/env python3
"""Packaged-APK policy gate (F-04, F-22) over `aapt2 dump badging` + `aapt2 dump xmltree` output.

Source AndroidManifest.xml declares only `android.permission.INTERNET`. AndroidX Core merges one
app-scoped `${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (for `ContextCompat` dynamic
receivers on API 26-32). This gate permits exactly:
  - `android.permission.INTERNET` (once), and
  - `${expected_package}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (at most once), ONLY when its
    merged `<permission>` declaration has signature base protection level (base mask 0xF == 0x2),
    with no `normal`/`dangerous` downgrade.

Both badging and binary-manifest `uses-sdk` values are checked when present; disagreement fails.
No network or third-party packages are used (stdlib only).
"""
from __future__ import annotations

import argparse
import re
import sys

EXPECTED_MIN_SDK = 26
EXPECTED_TARGET_SDK = 36
INTERNET = "android.permission.INTERNET"


def element_stanzas(tree: str, element: str) -> list[str]:
    """Split `aapt2 dump xmltree` into stanzas for top-level or nested `E: <element>` nodes."""
    out: list[str] = []
    cur: list[str] | None = None
    base = 0
    for line in tree.splitlines():
        m = re.match(r"^(\s*)E:\s+([\w-]+)", line)
        if m:
            indent = len(m.group(1))
            if cur is not None and indent <= base:
                out.append("\n".join(cur))
                cur = None
            if m.group(2) == element:
                cur, base = [line], indent
                continue
        if cur is not None:
            cur.append(line)
    if cur is not None:
        out.append("\n".join(cur))
    return out


def attr_int(stanza: str, name: str) -> int | None:
    """Read an android: int attribute from xmltree: `=(type 0x10)0x1a (Raw: "26")` or `=26`."""
    for line in stanza.splitlines():
        m = re.search(rf"(?:^|[\s:/]){re.escape(name)}\([^)]*\)=\s*", line)
        if not m:
            continue
        tail = line[m.end():]
        raw = re.search(r'\(Raw:\s*"(-?\d+)"\)', tail)
        if raw:
            return int(raw.group(1))
        # Skip `(type 0x10)` / `(type 0x10|0x...)` annotation before the value.
        val = re.sub(r"^\(type [^)]*\)\s*", "", tail)
        v = re.match(r"(?:0x([0-9a-fA-F]+)|(-?\d+))", val)
        if v:
            return int(v.group(1), 16) if v.group(1) else int(v.group(2))
    return None


def attr_str(stanza: str, name: str) -> str | None:
    for line in stanza.splitlines():
        m = re.search(rf'(?:^|[\s:/]){re.escape(name)}\([^)]*\)="([^"]*)"', line)
        if m:
            return m.group(1)
        m = re.search(rf'(?:^|[\s:/]){re.escape(name)}\([^)]*\)=.*?\(Raw:\s*"([^"]*)"\)', line)
        if m:
            return m.group(1)
    return None


def badging_perm_names(badging: str) -> list[str]:
    out: list[str] = []
    for line in badging.splitlines():
        if not line.startswith("uses-permission:"):
            continue
        m = re.search(r"name='([^']+)'", line)
        out.append(m.group(1) if m else line.split(":", 1)[1].strip())
    return out


def verify_apk_metadata(expected_package: str, badging: str, tree: str) -> list[str]:
    errors: list[str] = []
    compat = f"{expected_package}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"

    if f"package: name='{expected_package}'" not in badging:
        pkg_line = next((ln for ln in badging.splitlines() if ln.startswith("package:")), "<none>")
        errors.append(f"package mismatch: expected '{expected_package}', got {pkg_line}")

    badging_target = re.search(r"^targetSdkVersion:'(\d+)'", badging, re.M)
    # Build-tools 36 emits `minSdkVersion:'26'`; older aapt2/aapt emitted `sdkVersion:'26'`.
    badging_min = re.search(r"^(?:minSdkVersion|sdkVersion):'(\d+)'", badging, re.M)
    if not badging_target or int(badging_target.group(1)) != EXPECTED_TARGET_SDK:
        errors.append(f"badging targetSdk={badging_target.group(1) if badging_target else None}, expected {EXPECTED_TARGET_SDK}")
    if not badging_min or int(badging_min.group(1)) != EXPECTED_MIN_SDK:
        errors.append(f"badging minSdk={badging_min.group(1) if badging_min else None}, expected {EXPECTED_MIN_SDK}")

    sdk_blocks = element_stanzas(tree, "uses-sdk")
    if tree.strip() and not sdk_blocks:
        errors.append("xmltree present but no <uses-sdk> stanza found")
    tree_mins = [v for b in sdk_blocks if (v := attr_int(b, "minSdkVersion")) is not None]
    tree_tgts = [v for b in sdk_blocks if (v := attr_int(b, "targetSdkVersion")) is not None]
    if tree_mins != [EXPECTED_MIN_SDK]:
        errors.append(f"xmltree minSdkVersion={tree_mins}, expected [{EXPECTED_MIN_SDK}]")
    if tree_tgts != [EXPECTED_TARGET_SDK]:
        errors.append(f"xmltree targetSdkVersion={tree_tgts}, expected [{EXPECTED_TARGET_SDK}]")

    perms = badging_perm_names(badging)
    if perms.count(INTERNET) != 1:
        errors.append(f"INTERNET count={perms.count(INTERNET)}, expected exactly 1")
    allowed = {INTERNET, compat}
    for p in perms:
        if p not in allowed:
            errors.append(f"unexpected packaged uses-permission: {p}")
    if len(perms) != len(set(perms)):
        errors.append(f"duplicate packaged uses-permission entries: {perms}")

    if compat in perms:
        decls = [b for b in element_stanzas(tree, "permission") if attr_str(b, "name") == compat]
        if not decls:  # Fallback only if aapt2 omits name= quoting.
            decls = [b for b in element_stanzas(tree, "permission") if compat in b]
        levels = [attr_int(b, "protectionLevel") for b in decls]
        if not decls:
            errors.append(f"{compat} used without a merged <permission> declaration in xmltree")
        elif any(lvl is None or (lvl & 0xF) != 0x2 for lvl in levels):
            errors.append(f"{compat} must be signature-level (base 0x2), got protectionLevel={levels}")

    print(f"Package: {expected_package}")
    print(f"SDK: badging min/target = {badging_min.group(1) if badging_min else None}/{badging_target.group(1) if badging_target else None}; "
          f"xmltree min/target = {tree_mins}/{tree_tgts}")
    print(f"Packaged uses-permission: {perms}")
    return errors


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--package", required=True, help="Expected applicationId (incl. debug suffix for debug)")
    ap.add_argument("badging", help="Path to `aapt2 dump badging` output")
    ap.add_argument("xmltree", help="Path to `aapt2 dump xmltree --file AndroidManifest.xml` output")
    args = ap.parse_args(argv)
    with open(args.badging, encoding="utf-8") as f:
        badging = f.read()
    with open(args.xmltree, encoding="utf-8") as f:
        tree = f.read()
    errors = verify_apk_metadata(args.package, badging, tree)
    if errors:
        for e in errors:
            print(f"APK_GATE_ERROR: {e}")
        return 1
    print("APK_GATE_OK: package, minSdk 26, targetSdk 36, INTERNET + signature-only compat receiver permission")
    return 0


if __name__ == "__main__":
    sys.exit(main())
