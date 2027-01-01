#!/usr/bin/env python3
"""Drops the photo, video, audio and storage permissions that open_filex adds to the app.

We only open files the app saved in its own cache folder, and pick files with the system picker, so
none of them is needed. Google Play refuses apps that ask for READ_MEDIA_IMAGES or READ_MEDIA_VIDEO
without a core use for them. Run from mobile/ after `flutter create`.
"""
from pathlib import Path

MANIFEST = Path("android/app/src/main/AndroidManifest.xml")
UNWANTED = ("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_AUDIO", "READ_EXTERNAL_STORAGE")


def strip(s: str) -> str:
    if "tools:node" in s:
        return s  # already done
    root = '<manifest xmlns:android="http://schemas.android.com/apk/res/android"'
    assert s.count(root) == 1, "unexpected <manifest> tag"
    assert s.count("<application") == 1, "no single <application> tag"
    s = s.replace(root, root + ' xmlns:tools="http://schemas.android.com/tools"')
    lines = "".join(
        f'<uses-permission android:name="android.permission.{p}" tools:node="remove"/>\n    ' for p in UNWANTED)
    return s.replace("<application", lines + "<application")


if __name__ == "__main__":
    MANIFEST.write_text(strip(MANIFEST.read_text()))
    print("removed media permissions from", MANIFEST)
