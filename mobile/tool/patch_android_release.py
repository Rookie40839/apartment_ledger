#!/usr/bin/env python3
"""Patches the CI-generated android/app/build.gradle(.kts) for a signed Play release.

Run from mobile/ after `flutter create`. Fails loudly if the template no longer matches,
so a Flutter upgrade can never silently produce a debug-signed bundle.

Signing values come from android/key.properties (written by the release workflow, never committed).
"""
import re
import sys
from pathlib import Path

TARGET_SDK = 36  # Google Play requires API 36 for new apps and updates since 2026-08-31.


def patch_kts(s: str) -> str:
    if "keystoreProperties" in s:
        return s  # already patched
    s = "import java.io.FileInputStream\nimport java.util.Properties\n\n" + s
    props = (
        "val keystoreProperties = Properties()\n"
        'val keystorePropertiesFile = rootProject.file("key.properties")\n'
        "if (keystorePropertiesFile.exists()) {\n"
        "    keystoreProperties.load(FileInputStream(keystorePropertiesFile))\n"
        "}\n\n"
    )
    s, n = re.subn(r"(?m)^android\s*\{", props + "android {", s, count=1)
    assert n == 1, "no `android {` block found"
    signing = (
        "    signingConfigs {\n"
        '        create("release") {\n'
        '            keyAlias = keystoreProperties["keyAlias"] as String?\n'
        '            keyPassword = keystoreProperties["keyPassword"] as String?\n'
        '            storeFile = (keystoreProperties["storeFile"] as String?)?.let { file(it) }\n'
        '            storePassword = keystoreProperties["storePassword"] as String?\n'
        "        }\n"
        "    }\n\n"
    )
    s, n = re.subn(r"(?m)^(\s*)buildTypes\s*\{", signing + r"\1buildTypes {", s, count=1)
    assert n == 1, "no `buildTypes {` block found"
    s, n = re.subn(r'signingConfig\s*=\s*signingConfigs\.getByName\("debug"\)',
                   'signingConfig = signingConfigs.getByName("release")', s)
    assert n == 1, "release buildType does not sign with the debug key as expected"
    s, n = re.subn(r"targetSdk\s*=\s*flutter\.targetSdkVersion", f"targetSdk = {TARGET_SDK}", s)
    assert n == 1, "targetSdk line not found"
    return s


def main() -> None:
    kts = Path("android/app/build.gradle.kts")
    groovy = Path("android/app/build.gradle")
    if kts.exists():
        kts.write_text(patch_kts(kts.read_text()))
        print("patched", kts)
    elif groovy.exists():
        sys.exit("Groovy build.gradle template: extend patch_android_release.py before releasing")
    else:
        sys.exit("android/app/build.gradle(.kts) not found. Run `flutter create` first.")


if __name__ == "__main__":
    main()
