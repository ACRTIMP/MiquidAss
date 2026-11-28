"""Check process/layer boundaries without Android SDK or third-party Python packages."""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
failures = []
for module, forbidden in {
    "core": ("android.", "androidx.", "io.github.libxposed", "com.forgetwolf.miquidass.hook", "com.forgetwolf.miquidass.legacy"),
    "hook": ("androidx.compose", "com.forgetwolf.miquidass.ui", "com.forgetwolf.miquidass.config", "com.forgetwolf.miquidass.MiquidApplication"),
    "legacy": ("androidx.compose", "io.github.libxposed", "com.forgetwolf.miquidass.hook", "com.forgetwolf.miquidass.config"),
}.items():
    for file in (ROOT / module / "src/main").rglob("*"):
        if file.suffix not in (".kt", ".java"):
            continue
        for imported in re.findall(r"^import\s+([^\s;]+)", file.read_text(encoding="utf-8"), re.M):
            if imported.startswith(forbidden):
                failures.append(f"{file.relative_to(ROOT)}: forbidden dependency {imported}")

for module in ("core", "hook", "legacy"):
    text = (ROOT / module / "build.gradle.kts").read_text(encoding="utf-8")
    if 'project(":app")' in text or 'project(":hook")' in text and module != "hook":
        failures.append(f"{module}: backward build dependency")

if failures:
    raise SystemExit("\n".join(failures))
print("Architecture boundaries: OK")
