#!/usr/bin/env bash
set -euo pipefail

TAG="${1:-phase1-baseline}"
SKIP_MKA="${2:-}"
CERT_DIR="$HOME/.android-certs"
OUT_REL="$HOME/mindone-work/out-release/$TAG"
WIN_OUT="/mnt/c/Users/gawain/Documents/Antigravity/playground/ikko_mindone_prep/my_builds/$TAG"
mkdir -p "$OUT_REL"

# Ensure cts_uicc_2021 key also exists
if [ ! -f "$CERT_DIR/cts_uicc_2021.pk8" ]; then
    SUBJECT="/C=CN/ST=China/L=China/O=Gawain/OU=MindOne/CN=Gawain/emailAddress=weiwei19890607@hotmail.com"
    openssl genrsa -out "$CERT_DIR/cts_uicc_2021.key" 4096 2>/dev/null
    openssl req -new -x509 -sha256 -key "$CERT_DIR/cts_uicc_2021.key" -out "$CERT_DIR/cts_uicc_2021.x509.pem" -days 10000 -subj "$SUBJECT"
    openssl pkcs8 -in "$CERT_DIR/cts_uicc_2021.key" -topk8 -outform DER -out "$CERT_DIR/cts_uicc_2021.pk8" -nocrypt
    rm -f "$CERT_DIR/cts_uicc_2021.key"
    chmod 600 "$CERT_DIR/cts_uicc_2021.pk8"
    chmod 644 "$CERT_DIR/cts_uicc_2021.x509.pem"
fi

cd "$HOME/lineage"

T_START=$(date +%s)
if [ "$SKIP_MKA" != "--sign-only" ]; then
echo "=== [1/5] Starting mka target-files-package otatools signapk (-j24) ==="
(
    export BUILD_USERNAME="gawain"
    export BUILD_HOSTNAME="mindone"
    export MINDONE_COMMUNITY_BUILD="true"
    export MINDONE_PERSONAL_BUILD="false"
    export SKIP_KERNEL_BUILD="1"
    export USE_CCACHE=1
    export CCACHE_EXEC=/usr/bin/ccache
    export CCACHE_DIR="$HOME/ccache"
    export CCACHE_COMPRESS=1
    unset WITH_ADB_INSECURE

    set +u
    source build/envsetup.sh
    source vendor/lineage/vars/aosp_target_release
    export LINEAGE_BUILD="mindone"
    lunch "lineage_mindone-${aosp_target_release}-userdebug"
    set -u

    mka -j24 target-files-package otatools signapk
)
T_MKA=$(date +%s)
echo "=== mka completed in $((T_MKA - T_START))s ==="
ccache -s || true
fi

echo "=== [2/5] Signing target-files with Gawain private release keys ==="
SIGN_PATH="$PWD/prebuilts/jdk/jdk21/linux-x86/bin:$PWD/out/host/linux-x86/bin:$PATH"
UNSIGNED_TF="$(ls -1t out/target/product/mindone/obj/PACKAGING/target_files_intermediates/*-target_files*.zip 2>/dev/null | head -n 1 || true)"
if [ -z "$UNSIGNED_TF" ]; then
    TF_DIR="$(ls -1dt out/target/product/mindone/obj/PACKAGING/target_files_intermediates/*-target_files 2>/dev/null | head -n 1 || true)"
    [ -d "$TF_DIR" ] || { echo "FATAL: target_files output not found" >&2; exit 1; }
    UNSIGNED_TF="$OUT_REL/unsigned-target_files.zip"
    (cd "$TF_DIR" && zip -0 -r -q -y -X "$UNSIGNED_TF" .)
fi

SIGNED_TF="$OUT_REL/signed-target_files.zip"
DATE_STR="$(date -u +%Y%m%d)"
SIGNED_OTA="$OUT_REL/lineage-24.0-${DATE_STR}-UNOFFICIAL-mindone-${TAG}.zip"

PATH="$SIGN_PATH" out/host/linux-x86/bin/sign_target_files_apks -o \
    -d "$CERT_DIR" \
    -e GmsOverlay.apk= \
    -e GmsSettingsOverlay.apk= \
    -e GmsSettingsProviderOverlay.apk= \
    -e GmsSetupWizardOverlay.apk= \
    "$UNSIGNED_TF" "$SIGNED_TF"

echo "=== [3/5] Rebuilding signed images and checking VINTF ==="
PATH="$SIGN_PATH" out/host/linux-x86/bin/add_img_to_target_files -a --path out/host/linux-x86 "$SIGNED_TF"
PATH="$SIGN_PATH" out/host/linux-x86/bin/check_target_files_vintf --path out/host/linux-x86 "$SIGNED_TF"

echo "=== [4/5] Generating self-signed A/B OTA package ==="
PATH="$SIGN_PATH" out/host/linux-x86/bin/ota_from_target_files \
    --path out/host/linux-x86 \
    -k "$CERT_DIR/releasekey" \
    "$SIGNED_TF" "$SIGNED_OTA"

echo "=== [5/5] Extracting 6 fastboot boot images & verifying CN DTBO fix ==="
mkdir -p "$OUT_REL/images"
for img in boot.img vendor_boot.img dtbo.img vbmeta.img vbmeta_system.img vbmeta_vendor.img; do
    unzip -o -j -q "$SIGNED_TF" "IMAGES/$img" -d "$OUT_REL/images"
done

python3 - "$OUT_REL/images/dtbo.img" <<'PY'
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
            elif path.endswith("/panel2@0/port/endpoint") and pname == "phandle":
                seen["panel2_phandle"] = hex(struct.unpack(">I", pval)[0])
            elif path.endswith("/ports/port/endpoint") and pname == "remote-endpoint":
                seen["dsi_out"] = hex(struct.unpack(">I", pval)[0])
        elif "/__local_fixups__" in path and path.endswith("/ports/port/endpoint") and pname == "remote-endpoint":
            seen["local_fixup"] = hex(struct.unpack(">I", pval)[0])
    elif tok == 9:
        break
print("VERIFIED BUILT DTBO:", seen)
assert seen.get("panel2") == "sd5302h,dsi,vdo,amoled", f"CN panel2 fix missing: {seen}"
assert seen.get("dsi_out") == seen.get("panel2_phandle") and seen.get("local_fixup") == "0x0", f"Bad dsi_out/fixup: {seen}"
print("CN DTBO VERIFICATION PASSED 100%!")
PY

mkdir -p "$WIN_OUT"
cp -f "$SIGNED_OTA" "$WIN_OUT/"
cp -f "$OUT_REL/images/"*.img "$WIN_OUT/"
cp -f "$CERT_DIR/releasekey.x509.pem" "$WIN_OUT/"
(cd "$WIN_OUT" && sha256sum *.zip *.img releasekey.x509.pem > SHA256SUMS)

T_END=$(date +%s)
echo "================================================================"
echo "SUCCESS! Total build+sign time: $((T_END - T_START))s"
echo "Windows output dir: $WIN_OUT"
ls -lh "$WIN_OUT"
echo "================================================================"
