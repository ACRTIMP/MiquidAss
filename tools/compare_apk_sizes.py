"""Compare built APK file sizes without estimating from source or dependencies."""
import argparse
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("debug", type=Path)
    parser.add_argument("compact", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    debug, compact = args.debug.stat().st_size, args.compact.stat().st_size
    if debug <= 0 or compact <= 0:
        parser.error("Both APKs must be nonempty")
    saved = debug - compact
    report = (
        "## APK size comparison\n\n"
        "| Artifact | Bytes | MiB |\n|---|---:|---:|\n"
        f"| {args.debug.name} | {debug:,} | {debug / 1048576:.2f} |\n"
        f"| {args.compact.name} | {compact:,} | {compact / 1048576:.2f} |\n\n"
        f"Reduction: {saved:,} bytes ({saved / 1048576:.2f} MiB, {saved / debug:.1%}).\n\n"
        "Compact uses R8 and resource shrinking and excludes debug-only tooling. "
        "It uses the CI debug signing key and needs device acceptance before replacing debug. "
        "These are APK file sizes, not installed storage usage.\n"
    )
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(report, encoding="utf-8")
    print(report, end="")


if __name__ == "__main__":
    main()
