#!/usr/bin/env bash
set -euo pipefail

KLEAF_ROOT="$HOME/mindone-work/kleaf"
SRC_REPO="$HOME/mindone-work/kernel-src"
GKI_DIR="$KLEAF_ROOT/gki-prebuilt"
WS_DIR="$KLEAF_ROOT/ws"
KIT_DIR="$HOME/mindone-work/kernel-stage-kleaf"

mkdir -p "$KLEAF_ROOT" "$GKI_DIR" "$WS_DIR"

echo "=== [1/6] Applying clean source-level CN panel2@0 = sd5302h fix in mindone-overlay.dtso ==="
python3 - "$SRC_REPO/mindone/dts/mindone-overlay.dtso" <<'PY'
import sys
from pathlib import Path

p = Path(sys.argv[1])
s = p.read_text(encoding="utf-8")

old_block = """\tpanel2@0 {
\t\tcompatible = "ch13721c,dsi,vdo,amoled";
\t\treg = <0x01>;
\t\treset-gpios = <&pio>, <0x55 0x00>;
\t\tavdd-en-gpios = <&pio>, <0x30 0x00>;
\t\tdisp-pwm-gpios = <&pio>, <0x54 0x00>;
\t\tgate-ic = <0x12df>;
\t\tpinctrl-names = "default";

\t\tport {
\t\t\tpanel_in2: endpoint {
\t\t\t\tremote-endpoint = <&dsi_out>;
\t\t\t};
\t\t};
\t};

\tpanel3@0 {
\t\tcompatible = "sd5302h,dsi,vdo,amoled";
\t\treg = <0x02>;
\t\treset-gpios = <&pio>, <0x55 0x00>;
\t\tavdd-en-gpios = <&pio>, <0x30 0x00>;
\t\tdisp-pwm-gpios = <&pio>, <0x54 0x00>;
\t\tgate-ic = <0x12df>;
\t\tpinctrl-names = "default";

\t\tport {
\t\t\tpanel_in3: endpoint {
\t\t\t\tremote-endpoint = <&dsi_out>;
\t\t\t};
\t\t};
\t};

\tports {
\t\tport {
\t\t\tdsi_out: endpoint {
\t\t\t\tremote-endpoint = <&panel_in3>;
\t\t\t};
\t\t};
\t};"""

new_block = """\tpanel2@0 {
\t\t/* mindone-cn: CN V06 LK only has 2 panels compiled in (panel1=ch13726a, panel2=sd5302h) */
\t\tcompatible = "sd5302h,dsi,vdo,amoled";
\t\treg = <0x01>;
\t\treset-gpios = <&pio>, <0x55 0x00>;
\t\tavdd-en-gpios = <&pio>, <0x30 0x00>;
\t\tdisp-pwm-gpios = <&pio>, <0x54 0x00>;
\t\tgate-ic = <0x12df>;
\t\tpinctrl-names = "default";

\t\tport {
\t\t\tpanel_in2: endpoint {
\t\t\t\tremote-endpoint = <&dsi_out>;
\t\t\t};
\t\t};
\t};

\tpanel3@0 {
\t\tcompatible = "ch13721c,dsi,vdo,amoled";
\t\treg = <0x02>;
\t\treset-gpios = <&pio>, <0x55 0x00>;
\t\tavdd-en-gpios = <&pio>, <0x30 0x00>;
\t\tdisp-pwm-gpios = <&pio>, <0x54 0x00>;
\t\tgate-ic = <0x12df>;
\t\tpinctrl-names = "default";

\t\tport {
\t\t\tpanel_in3: endpoint {
\t\t\t\tremote-endpoint = <&dsi_out>;
\t\t\t};
\t\t};
\t};

\tports {
\t\tport {
\t\t\tdsi_out: endpoint {
\t\t\t\tremote-endpoint = <&panel_in2>;
\t\t\t};
\t\t};
\t};"""

if "mindone-cn: CN V06 LK" in s:
    print("CN panel DTS fix already applied.")
else:
    assert old_block in s, "Expected panel2/panel3 block not found in mindone-overlay.dtso"
    p.write_text(s.replace(old_block, new_block, 1), encoding="utf-8")
    print("Applied clean CN panel DTS fix to mindone-overlay.dtso!")
PY

git -C "$SRC_REPO" diff --stat

echo "=== [2/6] Fetching Google pinned GKI prebuilt from gki-base.json ==="
if [ ! -f "$GKI_DIR/Image.gz" ] || [ ! -f "$GKI_DIR/manifest.xml" ]; then
    python3 -B "$SRC_REPO/mindone/modules/tools/scripts/fetch-gki-prebuilt.py" \
        --gki-base "$SRC_REPO/mindone/gki-base.json" \
        --dest "$GKI_DIR"
else
    echo "GKI prebuilt already present in $GKI_DIR"
fi

echo "=== [3/6] Syncing pruned Kleaf DDK workspace ==="
cd "$WS_DIR"
if [ ! -d "$WS_DIR/build/kernel" ]; then
    repo init --standalone-manifest -u "file://$GKI_DIR/manifest.xml" --depth=1 --no-tags --no-repo-verify </dev/null
    mkdir -p .repo/local_manifests
    cat > .repo/local_manifests/prune-non-ddk.xml <<'XML'
<?xml version="1.0" encoding="UTF-8"?>
<manifest>
  <remove-project name="kernel/common" />
  <remove-project name="kernel/common-modules/wonder" />
  <remove-project name="kernel/common-modules/trusty" />
  <remove-project name="platform/external/virtio-media" />
  <remove-project name="kernel/common-modules/virtual-device" />
  <remove-project name="kernel/devices/google/raviole" />
  <remove-project name="platform/prebuilts/jdk/jdk11" />
  <remove-project name="platform/external/ltp" />
  <remove-project name="platform/bootable/libbootloader" />
  <remove-project name="platform/external/arm-trusted-firmware" />
  <remove-project name="platform/external/boringssl" />
  <remove-project name="platform/external/compiler-rt" />
  <remove-project name="platform/system/libufdt" />
  <remove-project name="platform/external/open-dice" />
  <remove-project name="platform/external/elfutils" />
  <remove-project name="platform/external/googletest" />
  <remove-project name="platform/external/mtools" />
  <remove-project name="platform/prebuilts/fuchsia_sdk" />
  <remove-project name="device/google/cuttlefish_vmm" />
  <remove-project name="platform/prebuilts/gcc/linux-x86/aarch64/aarch64-linux-android-4.9" />
  <remove-project name="platform/prebuilts/gcc/linux-x86/x86/x86_64-linux-android-4.9" />
  <remove-project name="platform/external/u-boot" />
</manifest>
XML
    repo sync -c --no-clone-bundle --no-tags --force-sync -j4 --retry-fetches=5
else
    echo "Kleaf DDK workspace already synced in $WS_DIR"
fi

echo "=== [4/6] Linking forked kernel source & configuring Kleaf bzlmod ==="
rm -rf "$WS_DIR/common"
ln -s "$SRC_REPO" "$WS_DIR/common"
printf 'common --host_platform=@platforms//host\n' > "$WS_DIR/user.bazelrc"

python3 -B - "$WS_DIR/build/kernel" "$GKI_DIR" <<'PY'
import sys
from pathlib import Path

bk = Path(sys.argv[1])
gki_dir = sys.argv[2]

vk = bk / "abi/verify_ksymtab.py"
text = vk.read_text(encoding="utf-8")
old = 'if export_type.startswith("EXPORT_SYMBOL") and object in args.objects:'
new = 'if export_type.startswith("EXPORT_SYMBOL") and (object in args.objects or os.path.basename(object) in args.objects):'
if new not in text and old in text:
    vk.write_text(text.replace(old, new, 1), encoding="utf-8")

zlib_build = bk / "kleaf/bzlmod/fake_modules/zlib/BUILD.bazel"
zlib_build.write_text(
    'alias(\n'
    '    name = "zlib",\n'
    '    actual = "@@+_repo_rules+zlib//:zlib",\n'
    '    visibility = ["//visibility:public"],\n'
    ')\n',
    encoding="utf-8",
)

mod_bazel = bk / "kleaf/bzlmod/bazel.MODULE.bazel"
mtext = mod_bazel.read_text(encoding="utf-8")
anchor = 'register_toolchains(\n    "@kleaf_clang_toolchain//:all",'
expected_path = f'local_artifact_path = "{gki_dir}"'
if "declare_kernel_prebuilts" not in mtext:
    assert anchor in mtext, "bazel.MODULE.bazel anchor not found"
    snippet = (
        'kernel_prebuilt_ext = use_extension(\n'
        '    "//build/kernel/kleaf:kernel_prebuilt_ext.bzl",\n'
        '    "kernel_prebuilt_ext",\n'
        ')\n'
        'kernel_prebuilt_ext.declare_kernel_prebuilts(\n'
        '    name = "gki_prebuilts",\n'
        f'    {expected_path},\n'
        '    target = "kernel_aarch64",\n'
        ')\n'
        'use_repo(kernel_prebuilt_ext, "gki_prebuilts")\n\n'
    )
    mod_bazel.write_text(mtext.replace(anchor, snippet + anchor, 1), encoding="utf-8")
print("Configured Kleaf build/kernel for prebuilt GKI")
PY

echo "=== [5/6] Building MindOne 6.18 modules + DTB + source-compiled CN DTBO via Bazel/Kleaf ==="
T0=$(date +%s)
tools/bazel --output_user_root="$KLEAF_ROOT/bazel-cache" build \
    --config=stamp \
    //common:gki_aarch64_protected_module_names \
    //common/mindone:mindone \
    //common/mindone:mindone_modules_install \
    //common/mindone:mindone_dtbo
T1=$(date +%s)
echo "=== Kleaf Bazel build finished in $((T1 - T0))s ==="

echo "=== [6/6] Staging Kleaf kernel outputs into $KIT_DIR ==="
rm -rf "$KIT_DIR"
mkdir -p "$KIT_DIR/dtb" "$KIT_DIR/modules" "$KIT_DIR/system_dlkm/flatten/lib/modules"

staging="$(find -L bazel-bin/common/mindone/mindone_modules_install/staging/lib/modules -mindepth 1 -maxdepth 1 -type d)"
find -L "$staging" -name '*.ko' -type f -exec cp -Lf {} "$KIT_DIR/modules/" \;

gkiko() {
    local name="$1" cand found
    for cand in "$name" "$(echo "$name" | tr _ -)" "$(echo "$name" | tr - _)"; do
        found="$(find -L "$GKI_DIR/system_dlkm" -name "$cand" -type f -not -path '*/unstripped/*' | head -n 1)"
        [ -n "$found" ] && { echo "$found"; return 0; }
    done
    return 1
}

cp -f common/mindone/vendor_dlkm.modules.load "$KIT_DIR/modules.load"
cp -f common/mindone/vendor_boot.modules.load "$KIT_DIR/modules.load.ramdisk"
cp -f common/mindone/vendor_boot.modules.load.recovery "$KIT_DIR/modules.load.recovery"
cp -f common/mindone/vendor_dlkm.modules.load "$KIT_DIR/vendor_dlkm.modules.load"
cp -f common/mindone/system_dlkm.modules.load "$KIT_DIR/modules.load.system"
cp -f common/mindone/system_dlkm.modules.load "$KIT_DIR/system_dlkm.modules.load"
cp -f "$GKI_DIR/system_dlkm.modules.blocklist" "$KIT_DIR/system_dlkm.modules.blocklist"
: > "$KIT_DIR/modules.load.exclude"

for lf in "$KIT_DIR/modules.load" "$KIT_DIR/modules.load.ramdisk" "$KIT_DIR/modules.load.recovery"; do
    while IFS= read -r mod; do
        [ -n "$mod" ] || continue
        [ -f "$KIT_DIR/modules/$mod" ] && continue
        found="$(gkiko "$mod")" && cp -Lf "$found" "$KIT_DIR/modules/$mod"
    done < "$lf"
done

prot="bazel-bin/common/gki/aarch64/protected_module_names"
while IFS= read -r pm; do
    [ -n "$pm" ] || continue
    base="$(basename "$pm" .ko).ko"
    for cand in $(printf '%s\n' "$base" "$(echo "$base" | tr _ -)" "$(echo "$base" | tr - _)" | sort -u); do
        [ -f "$KIT_DIR/modules/$cand" ] || continue
        found="$(gkiko "$base")"
        cp -Lf "$found" "$KIT_DIR/modules/$cand"
    done
done < "$prot"

for gf in "$GKI_DIR/system_dlkm/flatten/lib/modules"/*.ko; do
    [ -f "$gf" ] || continue
    cp -Lf "$gf" "$KIT_DIR/system_dlkm/flatten/lib/modules/"
    gb="$(basename "$gf")"
    for cand in $(printf '%s\n' "$gb" "$(echo "$gb" | tr _ -)" "$(echo "$gb" | tr - _)" | sort -u); do
        [ -f "$KIT_DIR/modules/$cand" ] || continue
        cmp -s "$gf" "$KIT_DIR/modules/$cand" || cp -Lf "$gf" "$KIT_DIR/modules/$cand"
    done
done

for a in Image Image.gz System.map vmlinux.symvers modules.builtin modules.builtin.modinfo gki-info.txt; do
    cp -Lf "$GKI_DIR/$a" "$KIT_DIR/$a"
done
cp -Lf bazel-bin/common/mindone/mindone/mindone.dtb "$KIT_DIR/dtb/mindone.dtb"
cp -Lf bazel-bin/common/mindone/mindone_dtbo/dtbo.img "$KIT_DIR/dtbo.img"
cp -Lf bazel-bin/common/mindone/mindone/Module.symvers "$KIT_DIR/Module.symvers"
cp -Lf bazel-bin/common/mindone/mindone_config/out_dir/.config "$KIT_DIR/kernel.config"

python3 -B common/mindone/tests/thermal-dt-check.py \
    bazel-bin/common/mindone/mindone/mindone.dtb \
    bazel-bin/common/mindone/mindone/mindone-overlay.dtbo

echo "=== Verifying source-compiled CN dtbo.img ==="
python3 - "$KIT_DIR/dtbo.img" <<'PY'
import struct, sys
data = open(sys.argv[1], "rb").read()
fdt_off = data.find(b"\xd0\x0d\xfe\xed")
assert fdt_off >= 0
magic, totalsize, off_dt_struct, off_dt_strings, _, _, _, _, sz_str, sz_struct = struct.unpack(">10I", data[fdt_off:fdt_off+40])
p = fdt_off + off_dt_struct
end = p + sz_struct
str_base = fdt_off + off_dt_strings
stack = []
seen = {}
while p < end:
    tok = struct.unpack(">I", data[p:p+4])[0]; p += 4
    if tok == 1:
        z = data.index(b"\x00", p); stack.append(data[p:z].decode()); p = (z + 4) & ~3
    elif tok == 2:
        stack.pop()
    elif tok == 3:
        plen, nameoff = struct.unpack(">II", data[p:p+8]); pval = data[p+8:p+8+plen]; p = (p + 8 + plen + 3) & ~3
        sz = data.index(b"\x00", str_base + nameoff); pname = data[str_base+nameoff:sz].decode()
        path = "/".join(stack)
        if "/__local_fixups__" not in path and "/__fixups__" not in path:
            if path.endswith("/panel2@0") and pname == "compatible":
                seen["panel2"] = pval.rstrip(b"\x00").decode()
            elif path.endswith("/panel3@0") and pname == "compatible":
                seen["panel3"] = pval.rstrip(b"\x00").decode()
            elif path.endswith("/panel2@0/port/endpoint") and pname == "phandle":
                seen["panel2_phandle"] = hex(struct.unpack(">I", pval)[0])
            elif path.endswith("/ports/port/endpoint") and pname == "remote-endpoint":
                seen["dsi_out"] = hex(struct.unpack(">I", pval)[0])
        elif "/__local_fixups__" in path and path.endswith("/ports/port/endpoint") and pname == "remote-endpoint":
            seen["local_fixup"] = hex(struct.unpack(">I", pval)[0])
    elif tok == 9:
        break
print("SOURCE-COMPILED CN DTBO:", seen)
assert seen["panel2"] == "sd5302h,dsi,vdo,amoled"
assert seen["panel3"] == "ch13721c,dsi,vdo,amoled"
assert seen["dsi_out"] == seen["panel2_phandle"]
assert seen["local_fixup"] == "0x0"
print("KLEAF 6.18 SOURCE-COMPILED CN DTBO VERIFIED 100%!")
PY

echo "=== KLEAF KERNEL BUILD COMPLETE! ==="
ls -lh "$KIT_DIR"
