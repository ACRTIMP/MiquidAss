"""Expose concise Gradle diagnostics in GitHub annotations and retain full logs as artifacts."""
import os
from pathlib import Path

path = Path("build.log") if Path("build.log").exists() else Path("sdk.log")
if not path.exists():
    print("No compiler log: failure occurred before the build step.")
    raise SystemExit(0)
lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
messages = [line for line in lines if line.startswith(("e: ", "error: ", "FAILURE:"))]
if path.name == "sdk.log":
    messages.extend(line for line in lines if any(word in line.lower() for word in ("error", "warning", "failed", "exception")))
for index, line in enumerate(lines):
    if line.startswith("* What went wrong:"):
        for detail in lines[index + 1:index + 26]:
            if detail.startswith("* Try:"):
                break
            if detail.strip():
                messages.append(detail)
for message in list(dict.fromkeys(messages))[:30]:
    escaped = message.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
    print("::error::" + escaped)
if summary := os.environ.get("GITHUB_STEP_SUMMARY"):
    with open(summary, "a", encoding="utf-8") as output:
        output.write("## Build diagnostics\n\n```text\n" + "\n".join(messages[:40]) + "\n```\n")
