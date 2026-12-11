"""Check this N4 change against the new ownership document; never edit files."""
from pathlib import Path
import re
import subprocess
import sys

root = Path(__file__).resolve().parents[2]


def git(*args):
    return subprocess.check_output(["git", "-c", "core.quotepath=false", *args], cwd=root).decode("utf-8").splitlines()


inputs = {
    "Danh_sach_tinh_nang_app_nhan_tin.md", "Hop_dong_tich_hop_v1.md",
    "Phan_cong_code_app_va_server_5_nguoi.md",
}
# README_N4.md is user-deleted and must not be restored; keep it allowed so its deletion is not flagged.
preexisting = {".idea/deploymentTargetSelector.xml"}
exact = {".gitignore", "settings.gradle.kts", "build.gradle.kts", "app/build.gradle.kts",
         "app/src/main/AndroidManifest.xml", "README_N4.md", ".github/workflows/android.yml"}
prefixes = (
    "docs/n4/", "android/app/", "android/foundation/contracts/", "android/foundation/ui/",
    "android/foundation/n4/", "android/feature/conversations/", "android/feature/calls/",
    "android/demo/conversations/", "app/src/debug/",
    "app/src/main/java/com/example/androidmessageapp/foundation/contracts/",
    "app/src/main/java/com/example/androidmessageapp/shell/",
    "app/src/test/java/com/example/androidmessageapp/n4/",
    "app/src/androidTest/java/com/example/androidmessageapp/n4/",
)
legacy_n4 = re.compile(r"^app/src/main/(java/com/example/androidmessageapp/feature/(n4|conversations|groups|polls|calls)/|res/[^/]+/n4_)")
changed = set(git("diff", "HEAD", "--name-only")) | set(git("ls-files", "--others", "--exclude-standard"))
outside = sorted(p for p in changed if p not in exact | inputs | preexisting
                 and not p.startswith(prefixes) and not legacy_n4.match(p))
errors = ["Outside N4 ownership: " + p for p in outside]

for feature, forbidden in (
    ("calls", ("feature.conversations.", "feature.groups.", "feature.polls.", "shell.", "feature.n4.N4Graph", "feature.n4.N4Feature", "feature.n4.ui.N4Activity", "feature.n4.ui.N4ViewModelFactory")),
    ("conversations", ("feature.calls.", "shell.", "feature.n4.N4Graph", "feature.n4.N4Feature", "feature.n4.ui.N4Activity", "feature.n4.ui.N4ViewModelFactory")),
):
    for source in (root / "android/feature" / feature / "src/main/java").rglob("*.java"):
        text = source.read_text(encoding="utf-8")
        for dependency in forbidden:
            if "com.example.androidmessageapp." + dependency in text:
                errors.append(f"Feature implementation dependency: {source.relative_to(root)} -> {dependency}")

if errors:
    print("\n".join(errors))
    sys.exit(1)
print("PASS: only N4-owned paths changed; conversation/calls modules use shared ports.")
print("Preserved pre-existing Android Studio change; root assignment documents are input files.")
