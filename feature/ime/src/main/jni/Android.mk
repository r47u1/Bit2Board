LOCAL_PATH := $(call my-dir)

# On-device offline Telegram TinyASR (Zapformer + Silero VAD, pure Rust staticlib).
# libtinyasr.a is a prebuilt binary (arm64-v8a) copied from the BornoBit project;
# it is not tracked through the Muse GitHub connector. The module is only built
# when the archive is present, so the app still builds (and voice typing falls
# back to the system recognizer) without it.
ifeq ($(TARGET_ARCH_ABI),arm64-v8a)
ifneq ($(wildcard $(LOCAL_PATH)/tinyasr/libs/$(TARGET_ARCH_ABI)/libtinyasr.a),)
include $(CLEAR_VARS)
LOCAL_MODULE := tinyasr_prebuilt
LOCAL_SRC_FILES := tinyasr/libs/$(TARGET_ARCH_ABI)/libtinyasr.a
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := bit2board_tinyasr
LOCAL_SRC_FILES := tinyasr_jni.c
LOCAL_C_INCLUDES := $(LOCAL_PATH)/tinyasr/include
LOCAL_CFLAGS := -std=c11 -O3 -D_GNU_SOURCE -fvisibility=hidden -Wall -Wextra -Werror=implicit-function-declaration
LOCAL_STATIC_LIBRARIES := tinyasr_prebuilt
LOCAL_LDFLAGS += -Wl,--gc-sections -Wl,--exclude-libs,ALL
LOCAL_LDLIBS := -llog -lm
include $(BUILD_SHARED_LIBRARY)
endif
endif
