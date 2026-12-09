"""Offline stdlib tests for tools/ci/verify-apk-metadata.py (run: python3 -m unittest discover -s tools/ci -p 'test_*.py')."""
import importlib.util
import pathlib
import unittest

_SPEC = importlib.util.spec_from_file_location(
    "verify_apk_metadata",
    pathlib.Path(__file__).with_name("verify-apk-metadata.py"),
)
assert _SPEC is not None and _SPEC.loader is not None
gate = importlib.util.module_from_spec(_SPEC)
_SPEC.loader.exec_module(gate)

PKG = "app.claudewrapper.locked.debug"
COMPAT = f"{PKG}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"


def make_tree(min_sdk: str = "26", tgt: str = "36", prot: str = "0x2", include_compat: bool = True) -> str:
    min_hex = hex(int(min_sdk))
    tgt_hex = hex(int(tgt))
    compat_xml = ""
    if include_compat:
        compat_xml = f"""    E: uses-permission (line=8)
      A: http://schemas.android.com/apk/res/android:name(0x01010003)="{COMPAT}" (Raw: "{COMPAT}")
    E: permission (line=9)
      A: http://schemas.android.com/apk/res/android:name(0x01010003)="{COMPAT}" (Raw: "{COMPAT}")
      A: http://schemas.android.com/apk/res/android:protectionLevel(0x01010003)={prot} (Raw: "{int(prot, 16)}")
"""
    return f"""N: android=http://schemas.android.com/apk/res/android (line=2)
  E: manifest (line=2)
    A: http://schemas.android.com/apk/res/android:versionCode(0x0101021b)=(type 0x10)0x1
    E: uses-sdk (line=5)
      A: http://schemas.android.com/apk/res/android:minSdkVersion(0x0101020c)=(type 0x10){min_hex} (Raw: "{min_sdk}")
      A: http://schemas.android.com/apk/res/android:targetSdkVersion(0x01010270)=(type 0x10){tgt_hex} (Raw: "{tgt}")
    E: uses-permission (line=7)
      A: http://schemas.android.com/apk/res/android:name(0x01010003)="android.permission.INTERNET" (Raw: "android.permission.INTERNET")
{compat_xml}    E: application (line=12)
      E: activity (line=14)
        E: intent-filter (line=16)
          E: action (line=17)
"""


def make_badging(perms=("android.permission.INTERNET", COMPAT), min_sdk: str = "26", tgt: str = "36", pkg: str = PKG) -> str:
    plines = "\n".join(f"uses-permission: name='{p}'" for p in perms)
    return (
        f"package: name='{pkg}' versionCode='1' versionName='1.0.0' compileSdkVersion='36' platformBuildVersionName='16'\n"
        f"minSdkVersion:'{min_sdk}'\ntargetSdkVersion:'{tgt}'\n{plines}\n"
        "application-label:'Claude (Locked)'\n"
        "launchable-activity: name='app.claudewrapper.locked.MainActivity'\n"
    )


class VerifyApkMetadataTest(unittest.TestCase):
    def test_valid_debug_with_androidx_compat_permission(self):
        self.assertEqual([], gate.verify_apk_metadata(PKG, make_badging(), make_tree()))

    def test_valid_release_without_compat_permission(self):
        rel = "app.claudewrapper.locked"
        self.assertEqual(
            [],
            gate.verify_apk_metadata(
                rel,
                make_badging(perms=("android.permission.INTERNET",), pkg=rel),
                make_tree(include_compat=False),
            ),
        )

    def test_rejects_extra_dangerous_permission(self):
        perms = ("android.permission.INTERNET", COMPAT, "android.permission.RECORD_AUDIO")
        errs = gate.verify_apk_metadata(PKG, make_badging(perms=perms), make_tree())
        self.assertTrue(any("RECORD_AUDIO" in e for e in errs), errs)

    def test_rejects_post_notifications_and_network_state(self):
        for extra in ("android.permission.POST_NOTIFICATIONS", "android.permission.ACCESS_NETWORK_STATE"):
            perms = ("android.permission.INTERNET", COMPAT, extra)
            self.assertNotEqual([], gate.verify_apk_metadata(PKG, make_badging(perms=perms), make_tree()))

    def test_rejects_wrong_package_or_debug_lookalike_compat(self):
        self.assertNotEqual([], gate.verify_apk_metadata(PKG, make_badging(pkg="app.other"), make_tree()))
        lookalike = "app.claudewrapper.locked.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"  # no .debug
        perms = ("android.permission.INTERNET", lookalike)
        self.assertNotEqual([], gate.verify_apk_metadata(PKG, make_badging(perms=perms), make_tree()))

    def test_rejects_non_signature_or_missing_compat_declaration(self):
        for prot in ("0x0", "0x1", "0x3"):
            errs = gate.verify_apk_metadata(PKG, make_badging(), make_tree(prot=prot))
            self.assertTrue(any("signature-level" in e for e in errs), (prot, errs))
        # Signature | privileged / appop / installer flags keep base 0x2 and remain signature-only.
        self.assertEqual([], gate.verify_apk_metadata(PKG, make_badging(), make_tree(prot="0x8002")))
        errs = gate.verify_apk_metadata(PKG, make_badging(), make_tree(include_compat=False))
        self.assertTrue(any("without a merged <permission>" in e for e in errs), errs)

    def test_rejects_missing_or_duplicate_internet(self):
        self.assertNotEqual(
            [],
            gate.verify_apk_metadata(PKG, make_badging(perms=(COMPAT,)), make_tree()),
        )
        perms = ("android.permission.INTERNET", "android.permission.INTERNET", COMPAT)
        self.assertNotEqual([], gate.verify_apk_metadata(PKG, make_badging(perms=perms), make_tree()))

    def test_rejects_wrong_or_disagreeing_sdk_levels(self):
        self.assertNotEqual([], gate.verify_apk_metadata(PKG, make_badging(), make_tree(min_sdk="24")))
        self.assertNotEqual([], gate.verify_apk_metadata(PKG, make_badging(min_sdk="24"), make_tree()))
        self.assertNotEqual([], gate.verify_apk_metadata(PKG, make_badging(tgt="35"), make_tree(tgt="35")))
        self.assertNotEqual([], gate.verify_apk_metadata(PKG, make_badging(), make_tree(tgt="37")))

    def test_parses_hex_only_attribute_without_raw_hint(self):
        tree = make_tree().replace(' (Raw: "26")', '').replace(' (Raw: "36")', '')
        self.assertEqual([26], [gate.attr_int(b, "minSdkVersion") for b in gate.element_stanzas(tree, "uses-sdk")])
        self.assertEqual([36], [gate.attr_int(b, "targetSdkVersion") for b in gate.element_stanzas(tree, "uses-sdk")])

    def test_accepts_legacy_sdk_version_label(self):
        legacy = make_badging().replace("minSdkVersion:", "sdkVersion:")
        self.assertEqual([], gate.verify_apk_metadata(PKG, legacy, make_tree()))

    def test_matches_real_build_tools_36_dump_shape(self):
        # Exact attribute/dump formatting observed in run 48199758417 (Check Run 147949691203).
        tree = f"""N: android=http://schemas.android.com/apk/res/android (line=2)
      E: uses-sdk (line=7)
        A: http://schemas.android.com/apk/res/android:minSdkVersion(0x0101020c)=26
        A: http://schemas.android.com/apk/res/android:targetSdkVersion(0x01010270)=36
      E: uses-permission (line=12)
        A: http://schemas.android.com/apk/res/android:name(0x01010003)="android.permission.INTERNET" (Raw: "android.permission.INTERNET")
      E: permission (line=14)
        A: http://schemas.android.com/apk/res/android:name(0x01010003)="{COMPAT}" (Raw: "{COMPAT}")
        A: http://schemas.android.com/apk/res/android:protectionLevel(0x01010009)=0x00000002
      E: uses-permission (line=18)
        A: http://schemas.android.com/apk/res/android:name(0x01010003)="{COMPAT}" (Raw: "{COMPAT}")
      E: application (line=24)
        A: http://schemas.android.com/apk/res/android:theme(0x01010000)=@0x7f0f010a
"""
        badging = (
            "package: name='app.claudewrapper.locked.debug' versionCode='1' versionName='1.0.0' "
            "platformBuildVersionName='16' platformBuildVersionCode='36' compileSdkVersion='36' compileSdkVersionCodename='16'\n"
            "minSdkVersion:'26'\ntargetSdkVersion:'36'\n"
            "uses-permission: name='android.permission.INTERNET'\n"
            f"uses-permission: name='{COMPAT}'\n"
            "application-label:'Claude (Locked)'\n"
        )
        self.assertEqual([], gate.verify_apk_metadata(PKG, badging, tree))
        bad = badging + "uses-permission: name='android.permission.CAMERA'\n"
        self.assertTrue(any("CAMERA" in e for e in gate.verify_apk_metadata(PKG, bad, tree)))


if __name__ == "__main__":
    unittest.main()
