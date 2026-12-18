#
# MindOne CN Extension Layer (decoupled from upstream device/ikko/mindone)
#
# 1. Built-in MindTheGapps 17 (arm64)
$(call inherit-product, vendor/mindone-cn/gapps/gapps.mk)

# 2. Fcitx5-Android 64-bit open-source IME + China localization overlays
PRODUCT_SOONG_NAMESPACES +=     vendor/mindone-cn/fcitx5     vendor/mindone-cn/overlays

PRODUCT_PACKAGES +=     Fcitx5Android     MindOneCnFrameworkOverlay     MindOneCnNetworkStackOverlay     MindOneCnSettingsProviderOverlay

# 3. Default China timezone property
PRODUCT_PRODUCT_PROPERTIES +=     persist.sys.timezone=Asia/Shanghai

# 4. MindOne Second Space (Xiaomi-style full secondary space UI + privapp permissions)
PRODUCT_SOONG_NAMESPACES += vendor/mindone-cn/secondspace
PRODUCT_PACKAGES += MindOneSecondSpace
