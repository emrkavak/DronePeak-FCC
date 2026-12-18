#!/usr/bin/env python3
"""Prove full-file parity of the DronePeak hardware core with pinned upstream FreeFCC.

Every core Kotlin file (main and test) and every profile JSON is compared with
`git show <COMMIT>:<path>`, normalizing only the mechanical package rename
com.freefcc.app -> com.dronepeak.app (package declarations, imports and string
literals). Any other differing line, including KDoc, is a parity failure.

FccViewModel.kt and DumlTransport.kt additionally carry the
documented 4G strip: upstream v1.6.3 kept a read-only 4G link check
(fourGMessage, 0x205, check4gLink, is4gDonglePresent, WLM_ABSTRACT, is4gBusy,
fourGLinkMode) which the 4G-removal mandate deleted. That strip is pure
deletion: after normalization the diff may contain '-' lines only, and every
contiguous removed block must be 4G-related. Any added or modified line, or a
removed block without a 4G marker, fails. RegionApplier.kt carried the same
strip once, but its one edited KDoc line was restored to upstream verbatim
(commit f7a9ab3), so it is held to plain byte-identity with no exception.
The read-only link-mode diagnostics that were NOT stripped (WlmProbe 0xe07
lines, the "4G link mode" report rows) stay identical to upstream and
therefore pass untouched.

DronePeak-owned identity-layer files are excluded from comparison and listed
as skipped. No network or hardware access; run from any directory.
"""
import difflib
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
COMMIT = "c1fe668b92f80d853d5f32e047296e1691590237"

LOCAL_MAIN = ROOT / "app/src/main/java/com/dronepeak/app"
LOCAL_TEST = ROOT / "app/src/test/java/com/dronepeak/app"
UPSTREAM_MAIN = "app/src/main/java/com/freefcc/app"
UPSTREAM_TEST = "app/src/test/java/com/freefcc/app"
LOCAL_PROFILES = ROOT / "app/src/main/assets/profiles"
UPSTREAM_PROFILES = "app/src/main/assets/profiles"

# DronePeak identity layer, from the merge plan's authoritative exclusion list.
# These legitimately differ from upstream and are never compared.
# ActivationGateReceiver.kt is the Task-3 addition that wraps the (unregistered)
# upstream BootReceiver behind the TOTP activation gate.
DRONEPEAK_OWNED = frozenset({
    # UI, design system, i18n, model picker
    "MainActivity.kt", "TextCatalog.kt", "DesignTokens.kt", "DroneModels.kt",
    "DronePeakApp.kt", "DesignPreviewActivity.kt",
    # TOTP activation gate
    "Totp.kt", "ActivationManager.kt", "ActivationScreen.kt",
    "ActivationGateReceiver.kt",
    # Floating shortcut
    "FloatingShortcutController.kt", "FloatingShortcutService.kt",
    "ShortcutInstallPolicy.kt", "ShortcutPosition.kt",
    "ShortcutStartupReceiver.kt",
    # DronePeak updater
    "UpdateChecker.kt", "UpdateDiagnostics.kt",
    "UpdateInstallCoordinator.kt", "UpdateInstallReceiver.kt",
    # Prefs namespace migration at v1.6.3 (dronepeak -> freefcc)
    "PrefsMigration.kt",
})

# Core files that may additionally show the documented 4G strip.
# RegionApplier.kt is deliberately absent: it was restored to upstream-identical
# (f7a9ab3), so any difference there is a parity failure, 4G-marked or not.
STRIP_FILES = frozenset({"FccViewModel.kt", "DumlTransport.kt"})

# A removed block counts as 4G-related when any of its lines mentions one of
# these. LocalSocket/LocalSocketAddress are listed because those imports existed
# only for the stripped is4gDonglePresent() unix-socket probe.
STRIP_MARKERS = (
    "fourGMessage", "fourGLinkMode", "is4gBusy", "check4gLink",
    "is4gDonglePresent", "WLM_ABSTRACT", "0x205", "/duss/mb/",
    "4G", "4g", "LocalSocket", "LocalSocketAddress",
)


def upstream_blob(path):
    return subprocess.check_output(
        ["git", "show", f"{COMMIT}:{path}"], cwd=ROOT, text=True
    )


def normalize(text):
    # The only accepted adaptation of core content: the package rename.
    return text.replace("com.freefcc.app", "com.dronepeak.app")


def upstream_dir_names(upstream_dir):
    return {
        line.rsplit("/", 1)[-1]
        for line in subprocess.check_output(
            ["git", "ls-tree", "-r", "--name-only", COMMIT, upstream_dir],
            cwd=ROOT, text=True).splitlines()
    }


def unified_diff(expected, actual, label):
    return "\n".join(difflib.unified_diff(
        expected, actual, fromfile=f"upstream/{label}", tofile=f"local/{label}",
        lineterm="",
    ))


def strip_violations(expected, actual):
    """Check the pure-deletion 4G strip. Returns (violations, blocks, lines)."""
    violations = []
    blocks = 0
    lines = 0
    for tag, i1, i2, _j1, _j2 in difflib.SequenceMatcher(
            a=expected, b=actual, autojunk=False).get_opcodes():
        if tag == "equal":
            continue
        if tag == "insert":
            violations.append(f"added lines at local {_j1 + 1}-{_j2}: strip must be pure deletion")
            continue
        if tag == "replace":
            violations.append(f"modified lines at upstream {i1 + 1}-{i2}: strip must be pure deletion")
            continue
        block = expected[i1:i2]
        if any(any(marker in line for marker in STRIP_MARKERS) for line in block):
            blocks += 1
            lines += len(block)
        else:
            violations.append(f"removed block at upstream {i1 + 1}-{i2} has no 4G marker")
    return violations, blocks, lines


class Report:
    def __init__(self):
        self.failures = []

    def ok(self, label, detail):
        print(f"PASS {label} ({detail})")

    def skip(self, label, reason):
        print(f"SKIP {label} ({reason})")

    def fail(self, label, reason, diff=""):
        self.failures.append(label)
        print(f"FAIL {label}: {reason}")
        if diff:
            print(diff.rstrip("\n"))


def check_file(report, label, upstream_path, local_path, allow_strip):
    expected = normalize(upstream_blob(upstream_path)).splitlines()
    actual = local_path.read_text().splitlines()
    if expected == actual:
        report.ok(label, "identical after package rename")
        return
    if not allow_strip:
        report.fail(label, "differs from upstream beyond the package rename",
                    unified_diff(expected, actual, label))
        return
    violations, blocks, lines = strip_violations(expected, actual)
    if violations:
        report.fail(label, "; ".join(violations),
                    unified_diff(expected, actual, label))
    else:
        report.ok(label, f"4G strip: {blocks} removed block(s), {lines} line(s)")


def check_no_freefcc_remnants(report):
    # Review focus: a missed package rename leaves com.freefcc strings that
    # break build or runtime. Search every text source under app/src.
    hits = []
    for pattern in ("*.kt", "*.kts", "*.java", "*.xml", "*.json", "*.properties"):
        for path in (ROOT / "app/src").rglob(pattern):
            if "com.freefcc" in path.read_text():
                hits.append(str(path.relative_to(ROOT)))
    if hits:
        report.fail("package remnants", "com.freefcc found in: " + ", ".join(sorted(hits)))
    else:
        report.ok("package remnants", "no com.freefcc under app/src")


def main():
    report = Report()
    upstream_main = upstream_dir_names(UPSTREAM_MAIN)
    upstream_tests = upstream_dir_names(UPSTREAM_TEST)

    # Main sources: everything not DronePeak-owned is core and must match.
    for path in sorted(LOCAL_MAIN.glob("*.kt")):
        name = path.name
        if name in DRONEPEAK_OWNED:
            report.skip(f"main/{name}", "DronePeak-owned")
        elif name in upstream_main:
            check_file(report, f"main/{name}", f"{UPSTREAM_MAIN}/{name}",
                       path, name in STRIP_FILES)
        else:
            report.fail(f"main/{name}", "core file has no upstream counterpart at " + COMMIT)
    for name in sorted(upstream_main - DRONEPEAK_OWNED):
        if not (LOCAL_MAIN / name).exists():
            report.fail(f"main/{name}", "upstream core file missing locally")

    # Tests: a local test without an upstream counterpart tests the
    # DronePeak layer (model picker, shortcut, i18n, TOTP) and is ours.
    for path in sorted(LOCAL_TEST.glob("*.kt")):
        name = path.name
        if name in upstream_tests:
            check_file(report, f"test/{name}", f"{UPSTREAM_TEST}/{name}",
                       path, name in STRIP_FILES)
        else:
            report.skip(f"test/{name}", "DronePeak-owned test")
    for name in sorted(upstream_tests):
        if not (LOCAL_TEST / name).exists():
            report.fail(f"test/{name}", "upstream core test missing locally")

    # Profile JSONs carry no package names, so normalization is a no-op and
    # they must match upstream exactly; 4g.json exists on neither side
    # (deleted upstream in v1.6.3) and must not reappear.
    local_profiles = {path.name for path in LOCAL_PROFILES.glob("*.json")}
    upstream_profiles = upstream_dir_names(UPSTREAM_PROFILES)
    for name in sorted(local_profiles & upstream_profiles):
        check_file(report, f"profiles/{name}", f"{UPSTREAM_PROFILES}/{name}",
                   LOCAL_PROFILES / name, False)
    for name in sorted(local_profiles - upstream_profiles):
        report.fail(f"profiles/{name}", "profile has no upstream counterpart at " + COMMIT)
    for name in sorted(upstream_profiles - local_profiles):
        report.fail(f"profiles/{name}", "upstream profile missing locally")

    check_no_freefcc_remnants(report)

    if report.failures:
        sys.exit(f"Parity failed: {', '.join(report.failures)}")
    print(f"Hardware core parity verified against {COMMIT}; "
          "DronePeak-owned identity layer excluded, 4G strip allowed as pure deletion.")


if __name__ == "__main__":
    main()
