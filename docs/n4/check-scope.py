"""Check this Social change against the new ownership document; never edit files."""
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
# README_Social.md is user-deleted and must not be restored; keep it allowed so its deletion is not flagged.
preexisting = {".idea/deploymentTargetSelector.xml"}
exact = {".gitignore", "settings.gradle.kts", "build.gradle.kts", "app/build.gradle.kts",
         "app/src/main/AndroidManifest.xml", "README_Social.md", ".github/workflows/android.yml", "docs/ARCHITECTURE.md",
         # IDE module list still references the renamed foundation module directory.
         ".idea/gradle.xml"}
# Updated 2026-12-13 for the social rename: the old android/ tree and :demo: modules
# no longer exist; the module now lives at app/foundation/social.
prefixes = (
    "docs/n4/", "app/foundation/contracts/", "app/foundation/ui/", "app/foundation/social/",
    "app/feature/conversations/", "app/feature/calls/", "app/feature/chat/", "app/shell/",
    "app/src/debug/", "app/src/main/java/com/example/androidmessageapp/shell/",
    "app/src/main/java/com/example/androidmessageapp/foundation/contracts/",
    "app/src/test/java/com/example/androidmessageapp/social/",
    "app/src/androidTest/java/com/example/androidmessageapp/social/",
    "app/src/androidTest/java/com/example/androidmessageapp/shell/",
    "app/src/chatHostTest/",
)
legacy_social = re.compile(r"^app/src/main/(java/com/example/androidmessageapp/feature/(social|conversations|groups|polls|calls)/|res/[^/]+/social_)")
changed = set(git("diff", "HEAD", "--name-only")) | set(git("ls-files", "--others", "--exclude-standard"))
outside = sorted(p for p in changed if p not in exact | inputs | preexisting
                 and not p.startswith(prefixes) and not legacy_social.match(p))
errors = ["Outside Social ownership: " + p for p in outside]

for feature, forbidden in (
    ("calls", ("feature.conversations.", "feature.groups.", "feature.polls.", "shell.", "feature.social.SocialGraph", "feature.social.SocialFeature", "feature.social.ui.SocialActivity", "feature.social.ui.SocialViewModelFactory")),
    ("conversations", ("feature.calls.", "shell.", "feature.social.SocialGraph", "feature.social.SocialFeature", "feature.social.ui.SocialActivity", "feature.social.ui.SocialViewModelFactory")),
):
    for source in (root / "app/feature" / feature / "src/main/java").rglob("*.java"):
        text = source.read_text(encoding="utf-8")
        for dependency in forbidden:
            if "com.example.androidmessageapp." + dependency in text:
                errors.append(f"Feature implementation dependency: {source.relative_to(root)} -> {dependency}")

if errors:
    print("\n".join(errors))
    sys.exit(1)
print("PASS: only Social-owned paths changed; conversation/calls modules use shared ports.")
print("Preserved pre-existing Android Studio change; root assignment documents are input files.")
