"""Validate entry discovery and that the framework API was not accidentally packaged."""
import argparse
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET
import zipfile
from inspect_contracts import Dex

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("apk")
parser.add_argument("--aapt2", help="Also verify module dimensions dynamically resolved by name")
args = parser.parse_args()
with zipfile.ZipFile(args.apk) as archive:
    prefix = "META-INF/xposed/"
    expected = {
        "java_init.list": "com.forgetwolf.miquidass.hook.ModuleEntry",
        "scope.list": "com.android.systemui",
    }
    for name, value in expected.items():
        assert archive.read(prefix + name).decode().strip() == value, f"Invalid {name}"
    properties = dict(line.split("=", 1) for line in archive.read(prefix + "module.prop")
                      .decode().splitlines() if line and not line.startswith("#"))
    assert properties["minApiVersion"] == "102"
    assert properties["targetApiVersion"] == "102"
    assert properties["staticScope"] == "true"
    classes = set()
    for name in archive.namelist():
        if name.startswith("classes") and name.endswith(".dex"):
            definitions = Dex(archive.read(name)).definitions()
            classes.update(member[0] for member in definitions["methods"])
    assert "Lcom/forgetwolf/miquidass/hook/ModuleEntry;" in classes, "Entry missing"
    bundled = sorted(name for name in classes if name.startswith("Lio/github/libxposed/api/"))
    assert not bundled, f"Compile-only framework API bundled: {bundled}"
print("APK discovery, scope and compile-only API: OK")
if args.aapt2:
    source = Path(__file__).resolve().parents[1] / "legacy/src/main/res/values/h3_notification_dimens.xml"
    expected = {item.attrib["name"] for item in ET.parse(source).getroot() if item.tag == "dimen"}
    table = subprocess.check_output([args.aapt2, "dump", "resources", args.apk], text=True, encoding="utf-8")
    missing = sorted(name for name in expected if f"dimen/{name}" not in table)
    assert not missing, f"Dynamically resolved H3 dimensions missing: {missing}"
    print(f"Dynamic H3 dimension names: OK ({len(expected)})")
