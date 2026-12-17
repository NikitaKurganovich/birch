CC ?= cc
PKG_CONFIG ?= $(if $(BIRCH_GTK_PKG_CONFIG),$(BIRCH_GTK_PKG_CONFIG),pkg-config)
BUILD_TYPE ?= debug
LINK_MODE ?= auto

ifeq ($(BUILD_TYPE),release)
  SHARED_CONFIG := releaseShared
  STATIC_CONFIG := releaseStatic
else
  SHARED_CONFIG := debugShared
  STATIC_CONFIG := debugStatic
endif

UNAME_S := $(shell uname -s)
ifneq (,$(findstring MINGW,$(UNAME_S))$(findstring MSYS,$(UNAME_S))$(findstring CYGWIN,$(UNAME_S)))
  TARGET_DIR := mingwX64
  TARGET := build/birch-interop-gtk-host.exe
  SHARED_LIB_FILE := birch_interop_gtk.dll
  STATIC_SYS_LIBS := -static-libgcc -static-libstdc++ -Wl,-Bstatic -lstdc++ -lwinpthread -Wl,-Bdynamic -lbcrypt
else ifeq ($(UNAME_S),Darwin)
  TARGET_DIR := macosArm64
  TARGET := build/birch-interop-gtk-host
  SHARED_LIB_FILE := libbirch_interop_gtk.dylib
  STATIC_SYS_LIBS := -lc++ -lobjc -framework Foundation
else
  TARGET_DIR := linuxX64
  TARGET := build/birch-interop-gtk-host
  SHARED_LIB_FILE := libbirch_interop_gtk.so
  STATIC_SYS_LIBS := -lstdc++ -ldl -lm -lpthread
endif

BIRCH_SHARED_DIR := $(abspath ../build/bin/$(TARGET_DIR)/$(SHARED_CONFIG))
BIRCH_STATIC_DIR := $(abspath ../build/bin/$(TARGET_DIR)/$(STATIC_CONFIG))
SHARED_LIB := $(BIRCH_SHARED_DIR)/$(SHARED_LIB_FILE)
STATIC_LIB := $(BIRCH_STATIC_DIR)/libbirch_interop_gtk.a

ifeq ($(LINK_MODE),static)
  RESOLVED_MODE := static
else ifeq ($(LINK_MODE),shared)
  RESOLVED_MODE := shared
else ifeq ($(LINK_MODE),auto)
  ifneq ($(wildcard $(STATIC_LIB)),)
    RESOLVED_MODE := static
  else
    RESOLVED_MODE := shared
  endif
else
  $(error Unsupported LINK_MODE=$(LINK_MODE); expected auto, static, or shared)
endif

ifeq ($(RESOLVED_MODE),static)
  LINK_BIRCH := "$(STATIC_LIB)"
  LINK_EXTRA := $(shell "$(PKG_CONFIG)" --libs fontconfig pangoft2) $(STATIC_SYS_LIBS)
  LINK_DEP := $(STATIC_LIB)
else
  LINK_EXTRA :=
  LINK_DEP := $(SHARED_LIB)
  ifeq ($(TARGET_DIR),mingwX64)
    LINK_BIRCH := "$(SHARED_LIB)"
  else
    LINK_BIRCH := -L"$(BIRCH_SHARED_DIR)" -lbirch_interop_gtk -Wl,-rpath,"$(BIRCH_SHARED_DIR)"
  endif
endif

CFLAGS := -std=c11 -Wall -Wextra -Wpedantic $(shell "$(PKG_CONFIG)" --cflags gtk4)
GTK_LIBS := $(shell "$(PKG_CONFIG)" --libs gtk4)
RESOURCE_DIR := $(abspath .)
RESOURCE_SOURCE := $(RESOURCE_DIR)/gtk_res.c

.PHONY: all clean run

all: $(TARGET)

$(TARGET): main.c birch_interop_gtk.h $(LINK_DEP) $(RESOURCE_SOURCE)
	@mkdir -p $(dir $@)
	$(CC) $(CFLAGS) -I$(RESOURCE_DIR) main.c $(RESOURCE_SOURCE) -o $@ $(LINK_BIRCH) $(GTK_LIBS) $(LINK_EXTRA)

run: $(TARGET)
	./$(TARGET)

clean:
	rm -rf build
