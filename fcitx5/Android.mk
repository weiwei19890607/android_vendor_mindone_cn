LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := Fcitx5Android
LOCAL_MODULE_CLASS := APPS
LOCAL_MODULE_TAGS := optional
LOCAL_MODULE_SUFFIX := $(COMMON_ANDROID_PACKAGE_SUFFIX)
LOCAL_SRC_FILES := Fcitx5Android.apk
LOCAL_CERTIFICATE := testkey
LOCAL_PRODUCT_MODULE := true
LOCAL_DEX_PREOPT := false
LOCAL_OPTIONAL_USES_LIBRARIES := androidx.window.extensions androidx.window.sidecar
LOCAL_PREBUILT_JNI_LIBS_arm64 := \
    lib/arm64-v8a/libFcitx5Config.so \
    lib/arm64-v8a/libFcitx5Core.so \
    lib/arm64-v8a/libFcitx5Utils.so \
    lib/arm64-v8a/libIMECore.so \
    lib/arm64-v8a/libIMEPinyin.so \
    lib/arm64-v8a/libIMETable.so \
    lib/arm64-v8a/libandroidfrontend.so \
    lib/arm64-v8a/libandroidkeyboard.so \
    lib/arm64-v8a/libandroidnotification.so \
    lib/arm64-v8a/libc++_shared.so \
    lib/arm64-v8a/libchttrans.so \
    lib/arm64-v8a/libclipboard.so \
    lib/arm64-v8a/libfullwidth.so \
    lib/arm64-v8a/libimselector.so \
    lib/arm64-v8a/libluaaddonloader.so \
    lib/arm64-v8a/libnative-lib.so \
    lib/arm64-v8a/libpinyin.so \
    lib/arm64-v8a/libpinyinhelper.so \
    lib/arm64-v8a/libpunctuation.so \
    lib/arm64-v8a/libquickphrase.so \
    lib/arm64-v8a/libscel2org5.so \
    lib/arm64-v8a/libspell.so \
    lib/arm64-v8a/libtable.so \
    lib/arm64-v8a/libunicode.so
include $(BUILD_PREBUILT)
