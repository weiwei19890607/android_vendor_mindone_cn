# android_vendor_mindone_cn

Decoupled China Mainland (国行) & Xiaomi-style Second Space extension layer for **iKKO MindOne** running LineageOS 24 (Android 17 + Kleaf 6.18).

## Included (Source Only — No Prebuilt Binaries or Signing Keys)
- **China Localization Overlays (`overlays/`)**:
  - `Asia/Shanghai` default timezone (`mindone_cn.mk`)
  - China NTP servers (`ntp.aliyun.com`, `ntp.ntsc.ac.cn`, `cn.pool.ntp.org`)
  - China 204 Captive Portal URLs (no Wi-Fi `!` warning)
  - Fcitx5-Android default enabled/selected IME overlay + `config_multiuserMaximumUsers=2` (`config_enableMultiUserUI=false`)
- **Xiaomi-Style Second Space (`secondspace/`, `sepolicy/`, `patches/`)**:
  - Full independent `USER_TYPE_FULL_SECONDARY` encrypted space (independent FBE CE/DE keys, launcher, Play Store, Fcitx5 dictionary)
  - Unified lockscreen dual-PIN/Pattern/Password routing (including cold-boot BFU CE unlock + anti-oracle shared lockout)
  - Silead dual-pool fingerprint instant switching (hard-rejected in all non-Keyguard apps/payments + hidden from Settings)
  - Stealth hardening (native Private Space disabled, silent user switch with no dialog, Storage "Other users" hidden, optional "Hide Main space entry" toggle)
  - 3-tier background CE auto-lock policy, zero-copy app cloning, controlled file transfer, and atomic delete from inside Second Space
  - Bilingual (English / Simplified Chinese) privileged UI (`MindOneSecondSpace`)
- **Build & Sign Scripts (`scripts/`)**: `build_kleaf_kernel.sh`, `build_and_sign.sh`

## Related Forks
- Device tree: `weiwei19890607/android_device_ikko_mindone` (`lineage-24.0`)
- Kernel tree: `weiwei19890607/android_kernel_ikko_mindone` (`mindone-cn-6.18`)
